import test from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import {
  claimNextCloudTask,
  closeDb,
  completeCloudTask,
  findCloudTaskById,
  findProjectById,
  findProjectFile,
  findUserByEmail,
  getDb,
  heartbeatCloudTask,
  insertCloudTask,
  insertUser,
  reclaimExpiredCloudTaskLeases,
  requestCloudTaskCancel,
  retryCloudTask,
  saveProject,
  saveProjectFile,
  setCloudTaskProgress,
} from "../src/db.ts";

const tursoUrl = process.env.TURSO_TEST_URL || "";
if (tursoUrl) {
  process.env.TURSO_DATABASE_URL = tursoUrl;
  delete process.env.CLOUD_DB_PATH;
}

test("Turso database keeps users, projects, files and tasks durable", { skip: !tursoUrl }, async () => {
  const id = randomUUID();
  const now = Date.now();
  try {
    closeDb();

    insertUser(`u-${id}`, `turso-${id}@example.test`, "hash", "salt", now);
    const user = findUserByEmail(`turso-${id}@example.test`);
    assert.equal(user?.id, `u-${id}`);

    saveProject({
      id: `p-${id}`,
      userId: `u-${id}`,
      repoId: 1,
      repoFullName: `sikoro/${id}`,
      repoOwner: "sikoro",
      repoName: id,
      defaultBranch: "main",
      htmlUrl: `https://github.com/sikoro/${id}`,
      now,
    });
    assert.equal(findProjectById(`u-${id}`, `p-${id}`)?.repoFullName, `sikoro/${id}`);

    saveProjectFile({ projectId: `p-${id}`, path: "README.md", content: "# durable", now });
    assert.equal(findProjectFile(`p-${id}`, "README.md")?.content, "# durable");

    insertCloudTask({
      id: `t-${id}`,
      userId: `u-${id}`,
      projectId: `p-${id}`,
      description: "write a file",
      status: "queued",
      now,
      maxAttempts: 2,
    });
    const claimed = claimNextCloudTask(`w-${id}`, now, 30_000);
    assert.equal(claimed?.id, `t-${id}`);
    assert.equal(claimed?.status, "running");
    assert.equal(claimed?.attempts, 1);
    assert.equal(heartbeatCloudTask(`t-${id}`, `w-${id}`, now + 1, 30_000), true);
    setCloudTaskProgress(`t-${id}`, `w-${id}`, 55, now + 2);
    assert.equal(completeCloudTask(`t-${id}`, `w-${id}`, '{"ok":true}', now + 3), true);
    const completed = findCloudTaskById(`t-${id}`);
    assert.equal(completed?.status, "succeeded");
    assert.equal(completed?.progress, 100);
    assert.equal(completed?.result, '{"ok":true}');

    insertCloudTask({
      id: `c-${id}`,
      userId: `u-${id}`,
      projectId: `p-${id}`,
      description: "cancel me",
      status: "queued",
      now,
      maxAttempts: 2,
    });
    claimNextCloudTask(`w-${id}-c`, now, 30_000);
    assert.equal(requestCloudTaskCancel(`u-${id}`, `c-${id}`, now + 4)?.status, "cancelled");
    assert.equal(retryCloudTask(`u-${id}`, `c-${id}`, now + 5)?.status, "queued");
    assert.equal(requestCloudTaskCancel(`u-${id}`, `c-${id}`, now + 6)?.status, "cancelled");

    insertCloudTask({
      id: `r-${id}`,
      userId: `u-${id}`,
      projectId: `p-${id}`,
      description: "recover me",
      status: "queued",
      now,
      maxAttempts: 2,
    });
    claimNextCloudTask(`w-${id}-r`, now, 1);
    await new Promise((resolve) => setTimeout(resolve, 10));
    const recovery = reclaimExpiredCloudTaskLeases(now + 1_000);
    assert.equal(recovery.requeued >= 1, true);
    assert.equal(findCloudTaskById(`r-${id}`)?.status, "queued");
  } finally {
    closeDb();
  }
});

test("Turso migrates an older cloud_tasks table in place", { skip: !tursoUrl }, () => {
  try {
    closeDb();
    const legacy = getDb("ignored");
    legacy.exec("DROP TABLE IF EXISTS cloud_tasks");
    legacy.exec(
      "CREATE TABLE cloud_tasks (id TEXT PRIMARY KEY, user_id TEXT NOT NULL, description TEXT NOT NULL, status TEXT NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
    );
    closeDb();

    const migrated = getDb("ignored");
    const columns = migrated
      .prepare("PRAGMA table_info(cloud_tasks)")
      .all()
      .map((row: { name?: unknown }) => String(row.name));
    for (const name of [
      "project_id",
      "kind",
      "attempts",
      "max_attempts",
      "next_attempt_at",
      "lease_owner",
      "lease_expires_at",
      "heartbeat_at",
      "started_at",
      "finished_at",
      "cancel_requested",
      "progress",
      "last_error",
      "result",
    ]) {
      assert.ok(columns.includes(name), `missing migrated column ${name}`);
    }
  } finally {
    closeDb();
  }
});
