import { createServer, type IncomingMessage, type ServerResponse } from "node:http";
import { validateCloudConfig } from "./config-validation.ts";
import { loadConfig } from "./config.ts";
import { createApiDependencies, createApiHandler } from "./http.ts";
import { createDefaultAiFilePlanner } from "./files.ts";
import { createDevelopmentTaskExecutor } from "./task-executor.ts";
import { initializeDatabase } from "./db.ts";
import { createOpenCodeCliAgent } from "./providers/opencode-agent.ts";
import { createHttpAppBuildApplier } from "./app-build-applier.ts";
import { createTaskWorker, type TaskWorker } from "./worker.ts";

console.log("cloud backend module loaded");

let workerHandle: TaskWorker | null = null;
let shutdownHooksRegistered = false;

export async function startCloudServer(): Promise<void> {
  const config = loadConfig();
  const configError = validateCloudConfig(config);
  if (configError) throw new Error(`invalid_cloud_config: ${configError}`);
  try {
    initializeDatabase();
    console.log(JSON.stringify({ scope: "database", event: "initialized", backend: config.database.backend }));
  } catch {
    // Do not log the driver error: it can contain connection details.
    console.error(JSON.stringify({ scope: "database", event: "initialization_failed" }));
    throw new Error("database_initialization_failed");
  }
  const apiHandler = createApiHandler(createApiDependencies(config));
  console.log(`starting cloud backend on ${config.host}:${config.port}`);
  const server = createServer((req: IncomingMessage, res: ServerResponse) => {
    apiHandler(req, res).catch((error) => {
      const safeError = error as { name?: string; status?: number; kind?: string };
      console.error("request failed", {
        name: safeError?.name ?? "unknown_error",
        status: safeError?.status,
        kind: safeError?.kind,
      });
      const status = (error as any)?.name === "AiModelFallbackError" ? 503 : 500;
      if (res.writableEnded || res.destroyed) return;
      if (!res.headersSent) {
        res.writeHead(status, { "Content-Type": "application/json" });
      }
      res.end(JSON.stringify({
        error: status === 503 ? "ai_fallback_exhausted" : "internal_error",
        message: status === 503 ? "all configured AI models are unavailable" : "internal error",
      }));
    });
  });
  server.listen(config.port, config.host, () => {
    console.log(`Cloud OpenCode backend listening on http://${config.host}:${config.port}`);
    if (config.workerEnabled && !workerHandle) {
      const executor = createDevelopmentTaskExecutor({
        aiFilePlanner: createDefaultAiFilePlanner(),
        codingAgent: createOpenCodeCliAgent({
          cliPath: config.openCodeCli || undefined,
          model: config.openCodeModel,
        }),
        codingEngine: config.codingEngine,
        appBuildApplier: createHttpAppBuildApplier(),
      });
      workerHandle = createTaskWorker(executor, {
        pollIntervalMs: config.workerPollMs,
        leaseMs: config.workerLeaseMs,
      });
      workerHandle.start();
      console.log(JSON.stringify({ scope: "task-worker", event: "started", codingEngine: config.codingEngine }));
    }
  });

  if (!shutdownHooksRegistered) {
    shutdownHooksRegistered = true;
    const shutdown = (signal: string) => {
      console.log(JSON.stringify({ scope: "server", event: "shutdown", signal }));
      const finish = () => server.close(() => process.exit(0));
      if (workerHandle) workerHandle.stop().then(finish, finish);
      else finish();
    };
    process.once("SIGTERM", () => shutdown("SIGTERM"));
    process.once("SIGINT", () => shutdown("SIGINT"));
  }
}
