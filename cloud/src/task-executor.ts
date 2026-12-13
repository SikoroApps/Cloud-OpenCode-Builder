import { runAiFallback } from "./ai.ts";
import { findProjectById, listProjectFiles, saveProjectFile } from "./db.ts";
import { validateFileContent, validateFilePath, type AiFilePlanner } from "./files.ts";
import type { CodingAgent, CodingAgentChange } from "./providers/opencode-agent.ts";
import type { AppBuildApplier } from "./app-build-applier.ts";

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
  /** Commits generated files and dispatches the cloud build through the backend. */
  appBuildApplier?: AppBuildApplier;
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
      let generationInstruction = String(task.kind || "develop") === "build_app"
        ? [
            instruction,
            "",
            "Implement this as a complete, buildable native Android app in the existing Kotlin/Jetpack Compose scaffold.",
            "Preserve the Gradle, AndroidManifest and resource files unless the feature needs a change.",
            "Use only dependencies already declared in app/build.gradle.kts; if a new dependency is required, update that file too.",
            "Return the full contents of every file you change. Keep the app runnable without a backend unless the request explicitly requires one.",
          ].join("\n")
        : instruction;
      if (String(task.kind || "develop") === "build_app" && !task.projectId) {
        throw new Error("project_required");
      }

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
      const projectKind = String(project.kind || "android") === "web" ? "web" : "android";
      if (String(task.kind || "develop") === "build_app" && projectKind === "web") {
        generationInstruction = [
          instruction,
          "",
          "Implement this as a complete, responsive static web application in the existing HTML, CSS and JavaScript scaffold.",
          "Keep the project dependency-free and runnable with `python3 -m http.server`.",
          "Preserve the existing package.json test script and update tests when behavior changes.",
          "Return the full contents of every file you change.",
        ].join("\n");
      }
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
              instruction: generationInstruction,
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
        const plan = await deps.aiFilePlanner({ instruction: generationInstruction, files: existingFiles });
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

      context.updateProgress(90);
      let appliedBuild: Awaited<ReturnType<AppBuildApplier>> | null = null;
      if (String(task.kind || "develop") === "build_app" && projectKind === "android") {
        if (!deps.appBuildApplier) throw new Error("app_build_applier_unavailable");
        appliedBuild = await deps.appBuildApplier({ task, changedFiles: applied, engine, model });
      }
      context.updateProgress(appliedBuild || projectKind === "web" ? 100 : 95);
      return {
        result: JSON.stringify({
          engine,
          model,
          projectKind,
          webProject: projectKind === "web",
          changedFiles: applied,
          rejectedFiles: rejected,
          fallbackReason,
          buildId: appliedBuild?.buildId ?? null,
          runId: appliedBuild?.runId ?? null,
          runUrl: appliedBuild?.runUrl ?? null,
          buildStatus: appliedBuild?.status ?? null,
          summary: appliedBuild
            ? `${engine} updated ${applied.length} file(s) and dispatched build ${appliedBuild.buildId}`
            : projectKind === "web"
              ? `${engine} updated ${applied.length} file(s) in the web project`
              : applied.length
                ? `${engine} updated ${applied.length} file(s)`
                : `${engine} produced no file changes`,
        }),
      };
    },
  };
}
