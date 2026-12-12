import { loadConfig } from "./config.ts";
import { closeDb } from "./db.ts";
import { createDefaultAiFilePlanner } from "./files.ts";
import { createOpenCodeFallbackAgent } from "./providers/opencode-agent.ts";
import { createHttpAppBuildApplier } from "./app-build-applier.ts";
import { createDevelopmentTaskExecutor } from "./task-executor.ts";
import { OPENCODE_FREE_MODELS, OPENROUTER_FREE_MODELS } from "./ai.ts";
import { createTaskWorker } from "./worker.ts";

const config = loadConfig();
if (config.database.backend !== "turso") {
  console.error(
    JSON.stringify({
      scope: "task-worker",
      event: "configuration_error",
      message: "TURSO_DATABASE_URL is required for the GitHub Actions worker",
    }),
  );
  process.exit(2);
}

const maxTasks = Math.max(1, Math.min(Number(process.env.CLOUD_WORKER_MAX_TASKS || 1), 5));
const budgetMs = Math.max(60_000, Number(process.env.CLOUD_WORKER_BUDGET_MS || 20 * 60_000));
const workerId = `gha-${process.env.GITHUB_RUN_ID || Date.now()}-${process.pid}`;

const configuredModels = (process.env.OPENCODE_MODELS || "")
  .split(",")
  .map((value) => value.trim())
  .filter(Boolean)
  .map((value) => (value.includes("/") ? value : `opencode/${value}`));
const modelCatalog = configuredModels.length
  ? configuredModels
  : [
      ...OPENROUTER_FREE_MODELS.map((candidate) => candidate.id),
      ...OPENCODE_FREE_MODELS.map((candidate) => candidate.id).slice(0, 2),
    ];
const uniqueModels = [...new Set(modelCatalog)];

const executor = createDevelopmentTaskExecutor({
  aiFilePlanner: createDefaultAiFilePlanner(),
  codingAgent: createOpenCodeFallbackAgent(uniqueModels, {
    cliPath: config.openCodeCli || undefined,
    timeoutMs: Math.max(60_000, Number(process.env.OPENCODE_MODEL_TIMEOUT_MS || 120_000)),
  }),
  codingEngine: config.codingEngine,
  appBuildApplier: createHttpAppBuildApplier(),
});
const worker = createTaskWorker(executor, {
  workerId,
  pollIntervalMs: 1_000,
  leaseMs: config.workerLeaseMs,
});

const deadline = Date.now() + budgetMs;
let handled = 0;
while (handled < maxTasks && Date.now() < deadline) {
  if (!(await worker.runOnce())) break;
  handled += 1;
}
closeDb();
console.log(JSON.stringify({ scope: "task-worker", event: "run_complete", workerId, handled }));
