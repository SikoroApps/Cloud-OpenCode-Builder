import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import {
  claimNextCloudTask,
  closeDb,
  findCloudTaskById,
  heartbeatCloudTask,
  insertCloudTask,
  reclaimExpiredCloudTaskLeases,
  requestCloudTaskCancel,
  retryCloudTask,
  updateCloudTaskStatus,
} from "../src/db.ts";
import { createTaskWorker } from "../src/worker.ts";
import type { TaskExecutor } from "../src/task-executor.ts";

function useTempDatabase(): { path: string; cleanup: () => void } {
  const directory = mkdtempSync(join(tmpdir(), "cloudopencode-db-"));
  process.env.CLOUD_DB_PATH = join(directory, "tasks.sqlite");
  closeDb();
  return {
    path: process.env.CLOUD_DB_PATH,
    cleanup: () => {
      closeDb();
      rmSync(directory, { recursive: true, force: true });
    },
  };
}

function seedTask(id: string, overrides: { maxAttempts?: number; now?: number } = {}): void {
  insertCloudTask({
    id,
    userId: "user-1",
    projectId: null,
    description: `task ${id}`,
    status: "queued",
    now: overrides.now ?? 1_000,
    maxAttempts: overrides.maxAttempts ?? 3,
  });
}

test("a claim is atomic so two workers cannot take the same task", () => {
  const db = useTempDatabase();
  try {
    seedTask("task-a");
    const first = claimNextCloudTask("worker-1", 2_000, 30_000);
    const second = claimNextCloudTask("worker-2", 2_000, 30_000);
    assert.equal(first?.id, "task-a");
    assert.equal(first?.status, "running");
    assert.equal(first?.leaseOwner, "worker-1");
    assert.equal(first?.attempts, 1);
    assert.equal(second, undefined);
  } finally {
    db.cleanup();
  }
});

test("a claimed task is not re-claimed until its lease expires", () => {
  const db = useTempDatabase();
  try {
    seedTask("task-b");
    assert.equal(claimNextCloudTask("worker-1", 1_000, 5_000)?.id, "task-b");
    assert.equal(claimNextCloudTask("worker-2", 4_000, 5_000), undefined);
    assert.equal(reclaimExpiredCloudTaskLeases(4_000).requeued, 0);
    const reclaimed = reclaimExpiredCloudTaskLeases(7_000);
    assert.equal(reclaimed.requeued, 1);
    const claimedAgain = claimNextCloudTask("worker-2", 7_000, 5_000);
    assert.equal(claimedAgain?.id, "task-b");
    assert.equal(claimedAgain?.attempts, 2);
  } finally {
    db.cleanup();
  }
});

test("expired leases fail once the retry budget is exhausted", () => {
  const db = useTempDatabase();
  try {
    seedTask("task-c", { maxAttempts: 1 });
    claimNextCloudTask("worker-1", 1_000, 1_000);
    const outcome = reclaimExpiredCloudTaskLeases(3_000);
    assert.equal(outcome.failed, 1);
    assert.equal(findCloudTaskById("task-c")?.status, "failed");
    assert.equal(findCloudTaskById("task-c")?.lastError, "worker_lease_expired");
  } finally {
    db.cleanup();
  }
});

test("worker executes a task and persists its result", async () => {
  const db = useTempDatabase();
  try {
    seedTask("task-d");
    const executor: TaskExecutor = {
      async execute(task, context) {
        context.updateProgress(50);
        assert.equal(task.id, "task-d");
        assert.equal(context.signal.aborted, false);
        return { result: JSON.stringify({ ok: true }) };
      },
    };
    const worker = createTaskWorker(executor, { workerId: "worker-1", now: () => 5_000, leaseMs: 30_000 });
    assert.equal(await worker.runOnce(), true);
    const task = findCloudTaskById("task-d");
    assert.equal(task?.status, "succeeded");
    assert.equal(task?.progress, 100);
    assert.equal(task?.result, JSON.stringify({ ok: true }));
    assert.equal(task?.finishedAt, 5_000);
    assert.equal(await worker.runOnce(), false);
  } finally {
    db.cleanup();
  }
});

test("a failing task is retried with backoff and then fails permanently", async () => {
  const db = useTempDatabase();
  try {
    seedTask("task-e", { maxAttempts: 2 });
    let attempts = 0;
    const executor: TaskExecutor = {
      async execute() {
        attempts += 1;
        throw new Error("engine exploded");
      },
    };
    let clock = 10_000;
    const worker = createTaskWorker(executor, { workerId: "worker-1", now: () => clock, leaseMs: 30_000, maxBackoffMs: 100 });
    assert.equal(await worker.runOnce(), true);
    const afterFirst = findCloudTaskById("task-e");
    assert.equal(afterFirst?.status, "queued");
    assert.equal(afterFirst?.attempts, 1);
    assert.match(String(afterFirst?.lastError), /engine exploded/);

    clock += 10_000;
    assert.equal(await worker.runOnce(), true);
    const afterSecond = findCloudTaskById("task-e");
    assert.equal(afterSecond?.status, "failed");
    assert.equal(afterSecond?.attempts, 2);
    assert.equal(attempts, 2);
  } finally {
    db.cleanup();
  }
});

test("cancelling a running task aborts the worker and marks it cancelled", async () => {
  const db = useTempDatabase();
  try {
    seedTask("task-f");
    let observedAbort = false;
    const executor: TaskExecutor = {
      async execute(task) {
        // Simulate the API cancelling the task while it is in flight.
        requestCloudTaskCancel("user-1", task.id, 2_000);
        assert.equal(heartbeatCloudTask(task.id, "worker-1", 2_000, 30_000), false);
        await new Promise((resolve) => setTimeout(resolve, 10));
        observedAbort = true;
        return { result: "should-not-be-recorded" };
      },
    };
    const worker = createTaskWorker(executor, { workerId: "worker-1", now: () => 2_000, leaseMs: 30_000 });
    assert.equal(await worker.runOnce(), true);
    const task = findCloudTaskById("task-f");
    assert.equal(task?.status, "cancelled");
    assert.equal(task?.result, null);
    assert.equal(observedAbort, true);
  } finally {
    db.cleanup();
  }
});

test("a cancelled or failed task can be retried", () => {
  const db = useTempDatabase();
  try {
    seedTask("task-g");
    claimNextCloudTask("worker-1", 1_000, 1_000);
    updateCloudTaskStatus("user-1", "task-g", "failed", 2_000);
    const retried = retryCloudTask("user-1", "task-g", 3_000);
    assert.equal(retried?.status, "queued");
    assert.equal(retried?.attempts, 0);
    assert.equal(retried?.lastError, null);
  } finally {
    db.cleanup();
  }
});
