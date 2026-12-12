import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { closeDb, findProjectFile, listProjectFiles, saveProject, saveProjectFile } from "../src/db.ts";
import { createDevelopmentTaskExecutor } from "../src/task-executor.ts";
import type { CodingAgent } from "../src/providers/opencode-agent.ts";
import type { AiFilePlanner } from "../src/files.ts";

function useTempDatabase(): { cleanup: () => void } {
  const directory = mkdtempSync(join(tmpdir(), "cloudopencode-exec-"));
  process.env.CLOUD_DB_PATH = join(directory, "exec.sqlite");
  closeDb();
  saveProject({
    id: "project-1",
    userId: "user-1",
    repoId: 1,
    repoFullName: "owner/repo",
    repoOwner: "owner",
    repoName: "repo",
    defaultBranch: "main",
    htmlUrl: "https://github.com/owner/repo",
    now: 1_000,
  });
  saveProjectFile({ projectId: "project-1", path: "app/build.gradle.kts", content: "plugins {}", now: 1_000 });
  return {
    cleanup: () => {
      closeDb();
      rmSync(directory, { recursive: true, force: true });
    },
  };
}

function context() {
  const progress: number[] = [];
  const controller = new AbortController();
  return {
    progress,
    context: {
      signal: controller.signal,
      updateProgress: (value: number) => progress.push(value),
    },
  };
}

test("a project task runs the coding agent and persists validated file changes", async () => {
  const db = useTempDatabase();
  try {
    const agent: CodingAgent = {
      name: "fake-opencode",
      async available() {
        return true;
      },
      async run({ instruction }) {
        assert.equal(instruction, "Add a settings screen");
        return {
          engine: "opencode-cli",
          model: "opencode/big-pickle",
          eventCount: 3,
          changes: [
            { path: "app/src/main/Settings.kt", content: "class Settings", change: "added" },
            { path: "app/build.gradle.kts", content: "plugins { id(\"x\") }", change: "modified" },
            { path: "../escape.kt", content: "nope", change: "added" },
            { path: "secrets.properties", content: "password=1", change: "added" },
          ],
        };
      },
    };
    const planner: AiFilePlanner = async () => ({ model: "unused", operations: [] });
    const executor = createDevelopmentTaskExecutor({ aiFilePlanner: planner, codingAgent: agent, codingEngine: "opencode" });
    const { progress, context: ctx } = context();

    const outcome = await executor.execute(
      { id: "task-1", userId: "user-1", projectId: "project-1", description: "Add a settings screen" },
      ctx,
    );
    const parsed = JSON.parse(outcome.result);
    assert.equal(parsed.engine, "opencode-cli");
    assert.equal(parsed.model, "opencode/big-pickle");
    assert.deepEqual(parsed.changedFiles.sort(), ["app/build.gradle.kts", "app/src/main/Settings.kt"]);
    assert.deepEqual(parsed.rejectedFiles.sort(), ["../escape.kt", "secrets.properties"]);
    assert.equal(findProjectFile("project-1", "app/src/main/Settings.kt")?.content, "class Settings");
    assert.equal(progress.at(-1), 95);
  } finally {
    db.cleanup();
  }
});

test("a build_app task applies generated files and dispatches a cloud build", async () => {
  const db = useTempDatabase();
  try {
    const agent: CodingAgent = {
      name: "fake-opencode",
      async available() {
        return true;
      },
      async run() {
        return {
          engine: "opencode-cli",
          model: "openrouter/google/gemma-4-26b-a4b-it:free",
          eventCount: 2,
          changes: [{ path: "app/src/main/Notes.kt", content: "class Notes", change: "added" }],
        };
      },
    };
    const planner: AiFilePlanner = async () => ({ model: "unused", operations: [] });
    let appliedInput: any = null;
    const executor = createDevelopmentTaskExecutor({
      aiFilePlanner: planner,
      codingAgent: agent,
      codingEngine: "opencode",
      appBuildApplier: async (input) => {
        appliedInput = input;
        return { buildId: "build-1", status: "queued", runId: null, runUrl: null };
      },
    });
    const { progress, context: ctx } = context();
    const outcome = await executor.execute(
      { id: "task-build", userId: "user-1", projectId: "project-1", description: "Build a notes app", kind: "build_app" },
      ctx,
    );
    const parsed = JSON.parse(outcome.result);
    assert.equal(parsed.buildId, "build-1");
    assert.deepEqual(parsed.changedFiles, ["app/src/main/Notes.kt"]);
    assert.equal(appliedInput.task.id, "task-build");
    assert.deepEqual(appliedInput.changedFiles, ["app/src/main/Notes.kt"]);
    assert.equal(progress.at(-1), 100);
  } finally {
    db.cleanup();
  }
});

test("a project task falls back to the AI planner when the agent fails in auto mode", async () => {
  const db = useTempDatabase();
  try {
    const agent: CodingAgent = {
      name: "broken-opencode",
      async available() {
        return true;
      },
      async run() {
        throw new Error("provider unavailable");
      },
    };
    const planner: AiFilePlanner = async () => ({
      model: "fallback-model",
      operations: [{ path: "app/src/main/Fallback.kt", content: "class Fallback" }],
    });
    const executor = createDevelopmentTaskExecutor({ aiFilePlanner: planner, codingAgent: agent, codingEngine: "auto" });
    const { context: ctx } = context();
    const outcome = await executor.execute(
      { id: "task-2", userId: "user-1", projectId: "project-1", description: "Add a fallback screen" },
      ctx,
    );
    const parsed = JSON.parse(outcome.result);
    assert.equal(parsed.engine, "ai-file-planner");
    assert.equal(parsed.model, "fallback-model");
    assert.match(String(parsed.fallbackReason), /provider unavailable/);
    assert.ok(listProjectFiles("project-1").some((file) => file.path === "app/src/main/Fallback.kt"));
  } finally {
    db.cleanup();
  }
});

test("opencode mode surfaces agent failures instead of silently falling back", async () => {
  const db = useTempDatabase();
  try {
    const agent: CodingAgent = {
      name: "broken-opencode",
      async available() {
        return true;
      },
      async run() {
        throw new Error("model not supported");
      },
    };
    const planner: AiFilePlanner = async () => ({ model: "unused", operations: [] });
    const executor = createDevelopmentTaskExecutor({ aiFilePlanner: planner, codingAgent: agent, codingEngine: "opencode" });
    const { context: ctx } = context();
    await assert.rejects(
      () => executor.execute({ id: "task-3", userId: "user-1", projectId: "project-1", description: "x" }, ctx),
      /model not supported/,
    );
  } finally {
    db.cleanup();
  }
});

test("opencode mode fails when the CLI is unavailable instead of using the planner", async () => {
  const db = useTempDatabase();
  try {
    const agent: CodingAgent = {
      name: "missing-opencode",
      async available() {
        return false;
      },
      async run() {
        throw new Error("should not run");
      },
    };
    let plannerCalls = 0;
    const executor = createDevelopmentTaskExecutor({
      aiFilePlanner: async () => {
        plannerCalls += 1;
        return { model: "unused", operations: [] };
      },
      codingAgent: agent,
      codingEngine: "opencode",
    });
    const { context: ctx } = context();
    await assert.rejects(
      () => executor.execute({ id: "task-5", userId: "user-1", projectId: "project-1", description: "x" }, ctx),
      /opencode_cli_unavailable/,
    );
    assert.equal(plannerCalls, 0);
  } finally {
    db.cleanup();
  }
});

test("a task without a project falls back to the coding agent when AI is exhausted", async () => {
  const db = useTempDatabase();
  try {
    const agent: CodingAgent = {
      name: "fake-opencode",
      async available() {
        return true;
      },
      async run({ instruction, files }) {
        assert.equal(instruction, "Explain Compose state");
        assert.deepEqual(files, []);
        return { engine: "opencode-cli", model: "opencode/big-pickle", eventCount: 4, changes: [] };
      },
    };
    const executor = createDevelopmentTaskExecutor({
      aiFilePlanner: async () => ({ model: "unused", operations: [] }),
      codingAgent: agent,
      aiRunner: async () => { throw new Error("ai_fallback_exhausted"); },
    });
    const { progress, context: ctx } = context();
    const outcome = await executor.execute(
      { id: "task-5", userId: "user-1", projectId: null, description: "Explain Compose state" },
      ctx,
    );
    const parsed = JSON.parse(outcome.result);
    assert.equal(parsed.engine, "opencode-cli");
    assert.equal(parsed.model, "opencode/big-pickle");
    assert.equal(parsed.eventCount, 4);
    assert.deepEqual(parsed.changedFiles, []);
    assert.deepEqual(progress, [25, 100]);
  } finally {
    db.cleanup();
  }
});

test("a task without a project is answered by the AI model chain", async () => {
  const db = useTempDatabase();
  const previous = process.env.CLOUD_AI_STUB;
  process.env.CLOUD_AI_STUB = "1";
  try {
    const executor = createDevelopmentTaskExecutor({
      aiFilePlanner: async () => ({ model: "unused", operations: [] }),
      codingEngine: "ai",
    });
    const { context: ctx } = context();
    const outcome = await executor.execute(
      { id: "task-4", userId: "user-1", projectId: null, description: "Explain Compose state" },
      ctx,
    );
    const parsed = JSON.parse(outcome.result);
    assert.equal(parsed.engine, "ai");
    assert.equal(parsed.model, "stub/local-test");
    assert.match(parsed.content, /Explain Compose state/);
  } finally {
    if (previous === undefined) delete process.env.CLOUD_AI_STUB;
    else process.env.CLOUD_AI_STUB = previous;
    db.cleanup();
  }
});
