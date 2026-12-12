import { runAiFallback } from "./ai.ts";
import { findProjectById, listProjectFiles, saveProjectFile } from "./db.ts";
import { validateFileContent, validateFilePath, type AiFilePlanner } from "./files.ts";
import type { CodingAgent, CodingAgentChange } from "./providers/opencode-agent.ts";

export interface TaskExecutionContext {
  signal: AbortSignal;
  updateProgress(progress: number): void;
}

export interface TaskExecutionResult {
  result: string;
}

export interface TaskExecutor {
  execute(task: any, context: TaskExecutionContext): Promise<TaskExecutionResult>;
}

export type CodingEngineMode = "auto" | "opencode" | "ai";

export interface DevelopmentTaskExecutorDeps {
  aiFilePlanner: AiFilePlanner;
  codingAgent?: CodingAgent;
  codingEngine?: CodingEngineMode;
  /** Injectable for tests; production uses the real provider fallback. */
  aiRunner?: typeof runAiFallback;
}

function summarize(error: unknown): string {
  if (error instanceof Error) return `${error.name}: ${error.message}`.slice(0, 500);
  return String(error).slice(0, 500);
}

/**
 * Executes a persistent development task. A task bound to a project runs the
 * coding engine (OpenCode CLI when available, otherwise the AI file planner),
 * validates every proposed file and persists the results as dirty project
 * files. A task with no project is answered by the AI model chain, falling
 * back to the coding agent when AI providers are unavailable.
 */
export function createDevelopmentTaskExecutor(deps: DevelopmentTaskExecutorDeps): TaskExecutor {
  const mode: CodingEngineMode = deps.codingEngine ?? "auto";
  const aiRunner = deps.aiRunner ?? runAiFallback;

  return {
    async execute(task: any, context: TaskExecutionContext): Promise<TaskExecutionResult> {
      const instruction = String(task.description ?? "").trim();
      if (!instruction) throw new Error("invalid_task_description");

      if (!task.projectId) {
        context.updateProgress(25);
        try {
          const answer = await aiRunner({
            messages: [
              { role: "system", content: "You are a senior Android engineer. Answer the user's request concisely and concretely." },
              { role: "user", content: instruction },
            ],
            signal: context.signal,
          });
          context.updateProgress(100);
          return {
            result: JSON.stringify({
              engine: "ai",
              model: answer.model,
              content: answer.content,
              changedFiles: [],
            }),
          };
        } catch (error) {
          if (mode === "ai" || !deps.codingAgent || !(await deps.codingAgent.available())) throw error;
          const outcome = await deps.codingAgent.run({ instruction, files: [], signal: context.signal });
          context.updateProgress(100);
          return {
            result: JSON.stringify({
              engine: outcome.engine,
              model: outcome.model,
              content: "",
              changedFiles: outcome.changes.map((change) => change.path),
              eventCount: outcome.eventCount,
              summary: `${outcome.engine} completed the task (${outcome.eventCount} event(s))`,
            }),
          };
        }
      }

      const project = findProjectById(String(task.userId), String(task.projectId));
      if (!project) throw new Error("project_not_found");
      const existingFiles = listProjectFiles(String(project.id)).map((file) => ({
        path: String(file.path),
        content: String(file.content),
      }));

      context.updateProgress(10);
      const changes: CodingAgentChange[] = [];
      let engine = "ai-file-planner";
      let model = "";
      let fallbackReason: string | null = null;

      if (mode !== "ai") {
        const available = Boolean(deps.codingAgent && (await deps.codingAgent.available()));
        if (!available && mode === "opencode") throw new Error("opencode_cli_unavailable");
        if (available && deps.codingAgent) {
          try {
            const outcome = await deps.codingAgent.run({
              instruction,
              files: existingFiles,
              signal: context.signal,
            });
            engine = outcome.engine;
            model = outcome.model;
            changes.push(...outcome.changes);
          } catch (error) {
            if (mode === "opencode") throw error;
            fallbackReason = summarize(error);
          }
        }
      }

      if (engine === "ai-file-planner") {
        context.updateProgress(40);
        const plan = await deps.aiFilePlanner({ instruction, files: existingFiles });
        model = plan.model;
        const existingPaths = new Set(existingFiles.map((file) => file.path));
        for (const operation of plan.operations) {
          changes.push({
            path: operation.path,
            content: operation.content,
            change: existingPaths.has(operation.path) ? "modified" : "added",
          });
        }
      }

      context.updateProgress(70);
      const applied: string[] = [];
      const rejected: string[] = [];
      const now = Date.now();
      for (const change of changes) {
        try {
          const path = validateFilePath(change.path);
          const content = validateFileContent(change.content);
          saveProjectFile({ projectId: String(project.id), path, content, now, source: engine });
          applied.push(path);
        } catch {
          rejected.push(change.path);
        }
      }

      context.updateProgress(95);
      return {
        result: JSON.stringify({
          engine,
          model,
          changedFiles: applied,
          rejectedFiles: rejected,
          fallbackReason,
          summary: applied.length
            ? `${engine} updated ${applied.length} file(s)`
            : `${engine} produced no file changes`,
        }),
      };
    },
  };
}
