import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { closeDb } from "../src/db.ts";
import { baseDependencies, registerUser, startServer } from "./phase6-8-helpers.ts";

function isolateDatabase(): () => void {
  const directory = mkdtempSync(join(tmpdir(), "cloudopencode-tasks-api-"));
  process.env.CLOUD_DB_PATH = join(directory, "tasks.sqlite");
  closeDb();
  return () => {
    closeDb();
    rmSync(directory, { recursive: true, force: true });
  };
}

test("task API exposes execution fields and supports retry", async () => {
  const cleanup = isolateDatabase();
  const server = await startServer(baseDependencies());
  try {
    const auth = await registerUser(server.baseUrl);
    const created = await fetch(`${server.baseUrl}/api/tasks`, {
      method: "POST",
      headers: { ...auth, "Content-Type": "application/json" },
      body: JSON.stringify({ description: "Add a dark theme" }),
    });
    assert.equal(created.status, 201);
    const task = ((await created.json()) as any).task;
    assert.equal(task.status, "queued");
    assert.equal(task.progress, 0);
    assert.equal(task.attempts, 0);
    assert.equal(task.maxAttempts, 3);
    assert.equal(task.result, null);

    const early = await fetch(`${server.baseUrl}/api/tasks/${task.id}/retry`, { method: "POST", headers: auth });
    assert.equal(early.status, 409);

    const failed = await fetch(`${server.baseUrl}/api/tasks/${task.id}`, {
      method: "PATCH",
      headers: { ...auth, "Content-Type": "application/json" },
      body: JSON.stringify({ status: "failed" }),
    });
    assert.equal(failed.status, 200);

    const retried = await fetch(`${server.baseUrl}/api/tasks/${task.id}/retry`, { method: "POST", headers: auth });
    assert.equal(retried.status, 200);
    const requeued = ((await retried.json()) as any).task;
    assert.equal(requeued.status, "queued");
    assert.equal(requeued.attempts, 0);

    const other = await registerUser(server.baseUrl);
    const forbidden = await fetch(`${server.baseUrl}/api/tasks/${task.id}/retry`, { method: "POST", headers: other });
    assert.equal(forbidden.status, 404);
  } finally {
    await server.close();
    cleanup();
  }
});
