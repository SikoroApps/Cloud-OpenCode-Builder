import { spawn } from "node:child_process";
import { mkdtemp, mkdir, readFile, readdir, rm, stat, writeFile } from "node:fs/promises";
import { accessSync, constants } from "node:fs";
import { delimiter, dirname, join, relative, resolve } from "node:path";
import { tmpdir } from "node:os";

export interface CodingAgentFile {
  path: string;
  content: string;
}

export interface CodingAgentChange extends CodingAgentFile {
  change: "added" | "modified";
}

export interface CodingAgentResult {
  engine: string;
  model: string;
  changes: CodingAgentChange[];
  eventCount: number;
}

export interface CodingAgentRunInput {
  instruction: string;
  files: CodingAgentFile[];
  signal?: AbortSignal;
}

export interface CodingAgent {
  readonly name: string;
  available(): Promise<boolean>;
  run(input: CodingAgentRunInput): Promise<CodingAgentResult>;
}

export class CodingAgentError extends Error {
  code: string;

  constructor(code: string, message = code) {
    super(message);
    this.name = "CodingAgentError";
    this.code = code;
  }
}

export interface OpenCodeCliAgentOptions {
  cliPath?: string;
  model?: string;
  timeoutMs?: number;
  env?: NodeJS.ProcessEnv;
}

const MAX_SNAPSHOT_FILE_BYTES = 300_000;
const MAX_SNAPSHOT_FILES = 2_000;
const IGNORED_DIRECTORIES = new Set([".git", "node_modules", ".opencode", "build", ".gradle"]);

// Host credentials are never forwarded to generated code. Only the provider
// keys the coding agent needs are kept.
const SECRET_ENV_DENYLIST = [
  /^GITHUB_TOKEN$/,
  /^GH_TOKEN$/,
  /^GITHUB_/,
  /^OPENHANDS_/,
  /^AWS_/,
  /^AZURE_/,
  /^GOOGLE_APPLICATION_CREDENTIALS$/,
  /^ACTIONS_/,
  /^ANDROID_KEYSTORE/,
  /^ANDROID_KEY/,
  /^CLOUD_/,
  /^TURSO_/,
  /^DATABASE_URL$/,
  /^RENDER_/,
];

function sanitizedEnv(base: NodeJS.ProcessEnv): NodeJS.ProcessEnv {
  const env: NodeJS.ProcessEnv = {};
  for (const [key, value] of Object.entries(base)) {
    if (value === undefined) continue;
    if (SECRET_ENV_DENYLIST.some((pattern) => pattern.test(key))) continue;
    env[key] = value;
  }
  env.NO_COLOR = "1";
  return env;
}

function resolveCli(candidate: string | undefined): string | null {
  if (candidate) {
    try {
      accessSync(candidate, constants.X_OK);
      return candidate;
    } catch {
      return null;
    }
  }
  const path = process.env.PATH || "";
  for (const directory of path.split(delimiter)) {
    if (!directory) continue;
    const full = join(directory, "opencode");
    try {
      accessSync(full, constants.X_OK);
      return full;
    } catch {
      // keep looking
    }
  }
  return null;
}

async function snapshotWorkspace(root: string): Promise<Map<string, string>> {
  const snapshot = new Map<string, string>();
  async function walk(directory: string): Promise<void> {
    if (snapshot.size >= MAX_SNAPSHOT_FILES) return;
    let entries;
    try {
      entries = await readdir(directory, { withFileTypes: true });
    } catch {
      return;
    }
    for (const entry of entries) {
      if (snapshot.size >= MAX_SNAPSHOT_FILES) return;
      if (entry.name.startsWith(".") && entry.name !== ".gitignore") continue;
      const full = join(directory, entry.name);
      if (entry.isDirectory()) {
        if (!IGNORED_DIRECTORIES.has(entry.name)) await walk(full);
        continue;
      }
      if (!entry.isFile()) continue;
      try {
        const info = await stat(full);
        if (info.size > MAX_SNAPSHOT_FILE_BYTES) continue;
        snapshot.set(relative(root, full).split("\\").join("/"), await readFile(full, "utf8"));
      } catch {
        // Unreadable files are skipped; the diff simply does not include them.
      }
    }
  }
  await walk(root);
  return snapshot;
}

function diffSnapshots(before: Map<string, string>, after: Map<string, string>): CodingAgentChange[] {
  const changes: CodingAgentChange[] = [];
  for (const [path, content] of after) {
    const previous = before.get(path);
    if (previous === undefined) changes.push({ path, content, change: "added" });
    else if (previous !== content) changes.push({ path, content, change: "modified" });
  }
  return changes;
}

export function createOpenCodeCliAgent(options: OpenCodeCliAgentOptions = {}): CodingAgent {
  const cliPath = options.cliPath ?? process.env.OPENCODE_CLI;
  const model = options.model ?? process.env.OPENCODE_MODEL ?? "opencode/big-pickle";
  const timeoutMs = Math.max(5_000, Math.min(options.timeoutMs ?? 300_000, 900_000));
  const baseEnv = options.env ?? process.env;

  return {
    name: "opencode-cli",

    async available(): Promise<boolean> {
      return resolveCli(cliPath) !== null;
    },

    async run({ instruction, files, signal }: CodingAgentRunInput): Promise<CodingAgentResult> {
      const resolvedCli = resolveCli(cliPath);
      if (!resolvedCli) throw new CodingAgentError("opencode_cli_unavailable");

      const workspace = await mkdtemp(join(tmpdir(), "cloudopencode-ws-"));
      try {
        for (const file of files) {
          const target = resolve(workspace, file.path);
          if (!target.startsWith(workspace + "/")) continue;
          await mkdir(dirname(target), { recursive: true });
          await writeFile(target, file.content, "utf8");
        }
        const before = await snapshotWorkspace(workspace);

        const timeout = AbortSignal.timeout(timeoutMs);
        const combined = signal ? AbortSignal.any([signal, timeout]) : timeout;
        const args = [
          "run",
          "--format", "json",
          "--auto",
          "--pure",
          "--dir", workspace,
          "--log-level", "ERROR",
          "-m", model,
          instruction,
        ];

        const outcome = await new Promise<{ code: number | null; errorEvent?: string; eventCount: number; stderr: string }>((resolvePromise, rejectPromise) => {
          const child = spawn(resolvedCli, args, {
            cwd: workspace,
            env: sanitizedEnv(baseEnv),
            stdio: ["ignore", "pipe", "pipe"],
          });
          let stdoutBuffer = "";
          let stderr = "";
          let eventCount = 0;
          let errorEvent: string | undefined;

          const handleLine = (line: string) => {
            const trimmed = line.trim();
            if (!trimmed) return;
            eventCount += 1;
            try {
              const event = JSON.parse(trimmed) as { type?: unknown; error?: { name?: unknown; data?: { message?: unknown } } };
              if (event?.type === "error" && !errorEvent) {
                const name = typeof event.error?.name === "string" ? event.error.name : "opencode_error";
                const message = typeof event.error?.data?.message === "string" ? event.error.data.message : "";
                errorEvent = message ? `${name}: ${message}` : name;
              }
            } catch {
              // Non-JSON output is ignored; only structured events are trusted.
            }
          };

          child.stdout.on("data", (chunk: Buffer) => {
            stdoutBuffer += chunk.toString("utf8");
            const lines = stdoutBuffer.split("\n");
            stdoutBuffer = lines.pop() ?? "";
            for (const line of lines) handleLine(line);
          });
          child.stderr.on("data", (chunk: Buffer) => {
            if (stderr.length < 4_000) stderr += chunk.toString("utf8");
          });

          const onAbort = () => child.kill("SIGKILL");
          combined.addEventListener("abort", onAbort, { once: true });

          child.on("error", (error) => {
            combined.removeEventListener("abort", onAbort);
            rejectPromise(new CodingAgentError("opencode_spawn_failed", error.message));
          });
          child.on("close", (code) => {
            combined.removeEventListener("abort", onAbort);
            if (stdoutBuffer) handleLine(stdoutBuffer);
            resolvePromise({ code, errorEvent, eventCount, stderr });
          });
        });

        if (combined.aborted) {
          throw new CodingAgentError(signal?.aborted ? "cancelled" : "opencode_timeout");
        }
        if (outcome.errorEvent) {
          throw new CodingAgentError("opencode_agent_error", outcome.errorEvent);
        }
        if (outcome.code !== 0) {
          throw new CodingAgentError("opencode_exit_nonzero", `exit ${outcome.code}: ${outcome.stderr.slice(0, 500)}`);
        }

        const after = await snapshotWorkspace(workspace);
        const changes = diffSnapshots(before, after);
        return { engine: "opencode-cli", model, changes, eventCount: outcome.eventCount };
      } finally {
        await rm(workspace, { recursive: true, force: true });
      }
    },
  };
}

export interface OpenCodeFallbackAgentOptions {
  /** Per-model timeout; the worker budget still bounds the whole task. */
  timeoutMs?: number;
  cliPath?: string;
  env?: NodeJS.ProcessEnv;
}

/**
 * Tries each configured OpenCode model in order. OpenRouter free models are
 * first in the worker catalog, with OpenCode Zen models as the final fallback.
 * A failed model never stops the chain; the task executor can still fall back
 * to the OpenRouter file planner when every CLI model fails.
 */
export function createOpenCodeFallbackAgent(models: string[], options: OpenCodeFallbackAgentOptions = {}): CodingAgent {
  const uniqueModels = [...new Set(models.map((model) => model.trim()).filter(Boolean))];
  if (!uniqueModels.length) throw new CodingAgentError("opencode_models_empty");
  const timeoutMs = Math.max(5_000, Math.min(options.timeoutMs ?? 180_000, 900_000));
  const agents = uniqueModels.map((model) => ({
    model,
    agent: createOpenCodeCliAgent({ cliPath: options.cliPath, model, timeoutMs, env: options.env }),
  }));

  return {
    name: "opencode-cli-fallback",

    async available(): Promise<boolean> {
      for (const { agent } of agents) {
        if (await agent.available()) return true;
      }
      return false;
    },

    async run(input: CodingAgentRunInput): Promise<CodingAgentResult> {
      const failures: string[] = [];
      for (const { model, agent } of agents) {
        if (input.signal?.aborted) throw new CodingAgentError("cancelled");
        try {
          return await agent.run(input);
        } catch (error) {
          if (input.signal?.aborted) throw new CodingAgentError("cancelled");
          const code = error instanceof CodingAgentError ? error.code : "opencode_model_failed";
          failures.push(`${model}:${code}`);
        }
      }
      throw new CodingAgentError("opencode_models_exhausted", failures.join("; ").slice(0, 800));
    },
  };
}
