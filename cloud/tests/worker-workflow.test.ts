import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const workflow = readFileSync(new URL("../../.github/workflows/cloud-task-worker.yml", import.meta.url), "utf8");

test("worker workflow runs on a schedule, dispatch and manual request", () => {
  assert.match(workflow, /repository_dispatch:/);
  assert.match(workflow, /types: \[cloud-task\]/);
  assert.match(workflow, /schedule:/);
  assert.match(workflow, /cron: "\*\/5 \* \* \* \*"/);
  assert.match(workflow, /workflow_dispatch:/);
});

test("worker workflow is read-only, serialized and bounded", () => {
  assert.match(workflow, /permissions:\n\s+contents: read/);
  assert.doesNotMatch(workflow, /contents: write/);
  assert.doesNotMatch(workflow, /pull_request_target/);
  assert.match(workflow, /concurrency:\n\s+group: cloud-task-worker/);
  assert.match(workflow, /cancel-in-progress: false/);
  assert.match(workflow, /timeout-minutes: 30/);
});

test("worker workflow validates remote Turso configuration before running", () => {
  assert.match(workflow, /TURSO_DATABASE_URL: \$\{\{ secrets\.TURSO_DATABASE_URL \}\}/);
  assert.match(workflow, /TURSO_AUTH_TOKEN: \$\{\{ secrets\.TURSO_AUTH_TOKEN \}\}/);
  assert.match(workflow, /TURSO_DATABASE_URL is not configured/);
  assert.match(workflow, /TURSO_AUTH_TOKEN is required/);
  assert.match(workflow, /points at loopback/);
  assert.match(workflow, /must use libsql:\/\/ or https:\/\//);
  assert.match(workflow, /SKIP_WORKER=1/);
});

test("worker workflow installs the real CLI and runs the durable worker", () => {
  assert.match(workflow, /npm ci --omit=dev/);
  assert.match(workflow, /opencode-ai@1\.19\.6/);
  assert.match(workflow, /opencode --version/);
  assert.match(workflow, /OPENROUTER_API_KEY: \$\{\{ secrets\.OPENROUTER_API_KEY \}\}/);
  assert.match(workflow, /OPENCODE_API_KEY: \$\{\{ secrets\.OPENCODE_API_KEY \}\}/);
  assert.match(workflow, /OPENCODE_ZEN_API_KEY: \$\{\{ secrets\.OPENCODE_ZEN_API_KEY \}\}/);
  assert.match(workflow, /OPENCODE_MODEL: \$\{\{ vars\.OPENCODE_MODEL \}\}/);
  assert.match(workflow, /src\/worker-cli\.ts/);
  assert.match(workflow, /CLOUD_WORKER_MAX_TASKS/);
  assert.match(workflow, /CLOUD_WORKER_BUDGET_MS/);
  assert.match(workflow, /OPENCODE_MODEL_TIMEOUT_MS/);
  assert.match(workflow, /upload-artifact@v7/);
  assert.match(workflow, /cloud-task-worker-log/);
});
