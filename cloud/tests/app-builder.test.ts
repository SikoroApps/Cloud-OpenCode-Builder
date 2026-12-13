import { test } from "node:test";
import assert from "node:assert/strict";
import { createServer, type Server } from "node:http";
import { mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { randomBytes } from "node:crypto";
import type { AddressInfo } from "node:net";
import type { GithubConfig } from "../src/config.ts";
import type { ApiDependencies } from "../src/http.ts";
import { createApiHandler } from "../src/http.ts";
import { GithubServiceError, type GithubService } from "../src/github.ts";
import type { AiFilePlanner } from "../src/files.ts";
import { claimNextCloudTask, findCloudTaskById, findCloudTask, findProjectByRepo, listProjectFiles } from "../src/db.ts";
import { createDevelopmentTaskExecutor } from "../src/task-executor.ts";
import { makeStoredZip } from "./test-zip.ts";

process.env.CLOUD_DB_PATH = join(mkdtempSync(join(tmpdir(), "co-app-builder-")), "test.sqlite");

const apkBytes = Buffer.from("debug-apk-from-github-actions");
const apkZip = makeStoredZip([{ name: "app/build/outputs/apk/debug/app-debug.apk", content: apkBytes }]);

function githubConfig(): GithubConfig {
  return {
    clientId: "client-id",
    clientSecret: "client-secret",
    redirectUri: "https://backend.example.invalid/api/github/oauth/callback",
    appCallbackUrl: "cloudopencode://github/callback",
    apiBaseUrl: "https://api.github.com",
    authBaseUrl: "https://github.com",
    tokenEncryptionKey: randomBytes(32),
  };
}

interface FakeState {
  committed: { path: string; content: string; branch?: string }[];
  dispatched: boolean;
  runCreatedAt: number;
  branches: { branch: string; sha: string }[];
  pullRequests: { title: string; head: string; base: string }[];
}

function fakeService(state: FakeState): GithubService {
  let run: any = null;
  return {
    authorizationUrl: (oauthState: string) => `https://github.example.invalid/authorize?state=${encodeURIComponent(oauthState)}`,
    async exchangeCode() {
      return { accessToken: "gh-token-do-not-expose", scope: "public_repo workflow", tokenType: "bearer" };
    },
    async fetchIdentity() {
      return { id: 42, login: "octocat" };
    },
    async revokeToken() {
      return true;
    },
    async listRepositories() {
      return [];
    },
    async getRepository() {
      throw new GithubServiceError("repository_not_found", 404);
    },
    async repositoryExists() {
      return false;
    },
    async createRepository(_token: string, input: { name: string }) {
      return {
        id: 77,
        fullName: `octocat/${input.name}`,
        name: input.name,
        owner: "octocat",
        isPrivate: false,
        defaultBranch: "main",
        htmlUrl: `https://github.com/octocat/${input.name}`,
        permissions: { admin: true, maintain: true, push: true, pull: true },
      };
    },
    async getFile() {
      return null;
    },
    async upsertFile(_token: string, input: { path: string; content: string; branch: string }) {
      state.committed.push({ path: input.path, content: input.content, branch: input.branch });
      return { sha: `sha-${input.path.length}`, htmlUrl: `https://github.com/octocat/app/blob/main/${input.path}` };
    },
    async getBranch(_token: string, input: { branch: string }) {
      return { name: input.branch, sha: "base-branch-sha" };
    },
    async createBranch(_token: string, input: { branch: string; sha: string }) {
      state.branches.push({ branch: input.branch, sha: input.sha });
      return { name: input.branch, sha: input.sha };
    },
    async createPullRequest(_token: string, input: { title: string; head: string; base: string }) {
      state.pullRequests.push({ title: input.title, head: input.head, base: input.base });
      return { number: 7, url: "https://github.com/octocat/app/pull/7" };
    },
    async dispatchWorkflow() {
      state.dispatched = true;
      state.runCreatedAt = Date.now();
      run = {
        id: 909,
        status: "in_progress",
        conclusion: null,
        createdAt: state.runCreatedAt,
        updatedAt: state.runCreatedAt,
        htmlUrl: "https://github.com/octocat/app/actions/runs/909",
        headBranch: "main",
        event: "workflow_dispatch",
      };
    },
    async listWorkflowRuns() {
      return run ? [run] : [];
    },
    async getWorkflowRun() {
      if (!run) throw new GithubServiceError("workflow_run_failed", 404);
      run = { ...run, status: "completed", conclusion: "success", updatedAt: Date.now() };
      return run;
    },
    async listWorkflowJobs() {
      return [{ id: 1, name: "build", status: "completed", conclusion: "success", steps: [] }];
    },
    async listWorkflowArtifacts() {
      return [{
        id: 55,
        name: "app-debug-apk",
        sizeInBytes: apkZip.length,
        expired: false,
        createdAt: Date.now(),
        htmlUrl: "https://github.com/octocat/app/actions/runs/909/artifacts/55",
      }];
    },
    async downloadWorkflowArtifact() {
      return { bytes: apkZip, suggestedFilename: "app-debug-apk.zip" };
    },
  };
}

function dependencies(service: GithubService): ApiDependencies {
  const aiFilePlanner: AiFilePlanner = async () => ({ model: "mock", operations: [] });
  return { githubConfig: githubConfig(), githubService: service, aiFilePlanner };
}

async function startServer(deps: ApiDependencies): Promise<{ baseUrl: string; close: () => Promise<void> }> {
  const server: Server = createServer(createApiHandler(deps));
  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
  const baseUrl = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
  deps.publicBaseUrl = baseUrl;
  return { baseUrl, close: () => new Promise<void>((resolve, reject) => server.close((error) => error ? reject(error) : resolve())) };
}

async function register(baseUrl: string): Promise<Record<string, string>> {
  const response = await fetch(`${baseUrl}/api/auth/register`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email: `app-${Date.now()}-${randomBytes(4).toString("hex")}@example.invalid`, password: "password-1234" }),
  });
  assert.equal(response.status, 201);
  return { Authorization: `Bearer ${String(((await response.json()) as any).token)}` };
}

async function connectGithub(baseUrl: string, auth: Record<string, string>): Promise<void> {
  const start = await fetch(`${baseUrl}/api/github/oauth/start`, { headers: auth });
  assert.equal(start.status, 200);
  const state = new URL(String(((await start.json()) as any).authorizationUrl)).searchParams.get("state") || "";
  const callback = await fetch(`${baseUrl}/api/github/oauth/callback?code=abc&state=${state}`, { redirect: "manual" });
  assert.equal(new URL(callback.headers.get("location") || "").searchParams.get("status"), "connected");
}

test("prompt creates a repository, durable task and cloud build; APK is resolved without a manual artifact ID", async () => {
  const state: FakeState = { committed: [], dispatched: false, runCreatedAt: 0, branches: [], pullRequests: [] };
  const deps = dependencies(fakeService(state));
  const server = await startServer(deps);
  try {
    const auth = await register(server.baseUrl);
    await connectGithub(server.baseUrl, auth);

    const jobResponse = await fetch(`${server.baseUrl}/api/app-builder/jobs`, {
      method: "POST",
      headers: { ...auth, "Content-Type": "application/json" },
      body: JSON.stringify({
        prompt: "Build a small notes app with a list, add note and delete note.",
        appName: "Notes App",
        packageName: "com.example.notes",
      }),
    });
    assert.equal(jobResponse.status, 201);
    const job = await jobResponse.json() as any;
    assert.equal(job.task.kind, "build_app");
    assert.equal(job.task.status, "queued");
    assert.equal(job.project.repoFullName.startsWith("octocat/"), true);
    assert.equal(job.automaticModelFallback, true);

    const claimed = claimNextCloudTask("app-builder-test-worker", Date.now(), 60_000);
    assert.equal(String(claimed.id), String(job.task.id));
    assert.equal(claimed.kind, "build_app");
    assert.ok(claimed.callbackToken);

    const badCallback = await fetch(`${server.baseUrl}/api/internal/tasks/${encodeURIComponent(String(job.task.id))}/apply`, {
      method: "POST",
      headers: { Authorization: "Bearer wrong-token", "Content-Type": "application/json" },
      body: "{}",
    });
    assert.equal(badCallback.status, 403);

    const applyResponse = await fetch(`${server.baseUrl}/api/internal/tasks/${encodeURIComponent(String(job.task.id))}/apply`, {
      method: "POST",
      headers: { Authorization: `Bearer ${String(claimed.callbackToken)}`, "Content-Type": "application/json" },
      body: JSON.stringify({ changedFiles: [], engine: "test", model: "test-model" }),
    });
    assert.equal(applyResponse.status, 201);
    const applied = await applyResponse.json() as any;
    assert.equal(applied.status, "queued");
    assert.ok(applied.buildId);
    assert.equal(state.dispatched, true);
    assert.ok(state.committed.some((file) => file.path === ".github/workflows/android-build.yml"));
    assert.ok(state.committed.some((file) => file.path === "app/src/main/java/com/example/notes/MainActivity.kt"));
    assert.equal(String(findCloudTaskById(String(job.task.id)).buildId), String(applied.buildId));

    const replay = await fetch(`${server.baseUrl}/api/internal/tasks/${encodeURIComponent(String(job.task.id))}/apply`, {
      method: "POST",
      headers: { Authorization: `Bearer ${String(claimed.callbackToken)}`, "Content-Type": "application/json" },
      body: "{}",
    });
    assert.equal(replay.status, 200);
    assert.equal(String((await replay.json() as any).buildId), String(applied.buildId));

    const refresh = await fetch(`${server.baseUrl}/api/projects/build/refresh`, {
      method: "POST",
      headers: { ...auth, "Content-Type": "application/json" },
      body: JSON.stringify({ buildId: applied.buildId }),
    });
    assert.equal(refresh.status, 200);
    assert.equal((await refresh.json() as any).build.runId, 909);
    const secondRefresh = await fetch(`${server.baseUrl}/api/projects/build/refresh`, {
      method: "POST",
      headers: { ...auth, "Content-Type": "application/json" },
      body: JSON.stringify({ buildId: applied.buildId }),
    });
    assert.equal(secondRefresh.status, 200);
    assert.equal((await secondRefresh.json() as any).build.conclusion, "success");

    const apkResponse = await fetch(`${server.baseUrl}/api/projects/build/apk?buildId=${encodeURIComponent(String(applied.buildId))}`, { headers: auth });
    assert.equal(apkResponse.status, 200);
    const apk = await apkResponse.json() as any;
    assert.equal(apk.artifactId, 55);
    assert.equal(apk.filename, "app-debug.apk");
    assert.ok(String(apk.downloadUrl).startsWith("http://127.0.0.1:"));
    assert.equal(apk.sha256.length, 64);

    const download = await fetch(apk.downloadUrl);
    assert.equal(download.status, 200);
    assert.deepEqual(Buffer.from(await download.arrayBuffer()), apkBytes);

    const me = await (await fetch(`${server.baseUrl}/api/auth/me`, { headers: auth })).json() as any;
    assert.equal(findCloudTask(String(me.user.id), String(job.task.id)).kind, "build_app");
  } finally {
    await server.close();
  }
});

test("a revoked GitHub token is reported as reconnection, never as a Cloud session 401", async () => {
  const state: FakeState = { committed: [], dispatched: false, runCreatedAt: 0, branches: [], pullRequests: [] };
  const service = fakeService(state);
  service.listRepositories = async () => {
    throw new GithubServiceError("repository_list_failed", 401);
  };
  const server = await startServer(dependencies(service));
  try {
    const auth = await register(server.baseUrl);
    await connectGithub(server.baseUrl, auth);
    const response = await fetch(`${server.baseUrl}/api/github/repositories`, { headers: auth });
    assert.equal(response.status, 409);
    assert.deepEqual(await response.json(), { error: "github_reconnect_required" });
  } finally {
    await server.close();
  }
});

test("web app jobs scaffold a runnable site and skip the Android build", async () => {
  const state: FakeState = { committed: [], dispatched: false, runCreatedAt: 0, branches: [], pullRequests: [] };
  const server = await startServer(dependencies(fakeService(state)));
  try {
    const auth = await register(server.baseUrl);
    await connectGithub(server.baseUrl, auth);
    const created = await fetch(`${server.baseUrl}/api/app-builder/jobs`, {
      method: "POST",
      headers: auth,
      body: JSON.stringify({ kind: "web", prompt: "Build a portfolio website", appName: "Portfolio" }),
    });
    assert.equal(created.status, 201);
    const job = await created.json();
    assert.equal(job.project.kind, "web");
    assert.equal(job.task.kind, "build_app");

    const files = listProjectFiles(String(job.project.id)).map((file) => String(file.path));
    assert.ok(files.includes("index.html"));
    assert.ok(files.includes("src/app.js"));
    assert.ok(files.includes("tests/app.test.mjs"));
    assert.ok(files.includes(".github/workflows/web-test.yml"));
    assert.equal(files.some((path) => path.endsWith("AndroidManifest.xml")), false);

    const claimed = claimNextCloudTask("worker-web", Date.now(), 30_000);
    assert.ok(claimed);
    let buildApplied = false;
    const executor = createDevelopmentTaskExecutor({
      codingEngine: "ai",
      aiFilePlanner: (async () => ({
        model: "test-model",
        operations: [{ path: "src/app.js", content: "export const greeting = (name) => `Hi ${name}`;" }],
      })) as AiFilePlanner,
      appBuildApplier: async () => {
        buildApplied = true;
        throw new Error("Android build must not run for a web project");
      },
    });
    const outcome = await executor.execute(claimed, {
      signal: new AbortController().signal,
      updateProgress: () => {},
    });
    const result = JSON.parse(outcome.result);
    assert.equal(result.projectKind, "web");
    assert.equal(result.webProject, true);
    assert.equal(result.buildId, null);
    assert.equal(buildApplied, false);

    const linkResponse = await fetch(`${server.baseUrl}/api/projects/archive/link`, {
      method: "POST",
      headers: auth,
      body: "{}",
    });
    assert.equal(linkResponse.status, 200);
    const link = await linkResponse.json();
    assert.match(link.downloadUrl, /^\/api\/projects\/archive\?grant=/);
    const zipResponse = await fetch(link.url);
    assert.equal(zipResponse.status, 200);
    assert.equal(zipResponse.headers.get("content-type"), "application/zip");
    assert.equal(zipResponse.headers.get("x-project-kind"), "web");
    const bytes = Buffer.from(await zipResponse.arrayBuffer());
    assert.equal(bytes.readUInt32LE(0), 0x04034b50);
    const reused = await fetch(link.url);
    assert.equal(reused.status, 403);
  } finally {
    await server.close();
  }
});

test("pull request route commits dirty files to a new branch", async () => {
  const state: FakeState = { committed: [], dispatched: false, runCreatedAt: 0, branches: [], pullRequests: [] };
  const server = await startServer(dependencies(fakeService(state)));
  try {
    const auth = await register(server.baseUrl);
    await connectGithub(server.baseUrl, auth);
    const created = await fetch(`${server.baseUrl}/api/app-builder/jobs`, {
      method: "POST",
      headers: auth,
      body: JSON.stringify({ kind: "web", prompt: "Build a small site", appName: "Small Site" }),
    });
    assert.equal(created.status, 201);

    const response = await fetch(`${server.baseUrl}/api/projects/pull-request`, {
      method: "POST",
      headers: auth,
      body: JSON.stringify({ title: "Add web project", body: "Generated by test" }),
    });
    assert.equal(response.status, 201);
    const result = await response.json();
    assert.match(result.branch, /^cloud-open-code\//);
    assert.equal(result.pullRequest.number, 7);
    assert.equal(result.pullRequest.url, "https://github.com/octocat/app/pull/7");
    assert.equal(state.branches.length, 1);
    assert.equal(state.branches[0].sha, "base-branch-sha");
    assert.equal(state.pullRequests.length, 1);
    assert.equal(state.pullRequests[0].head, result.branch);
    assert.equal(state.pullRequests[0].base, "main");
    assert.ok(state.committed.length > 0);
    assert.ok(state.committed.every((entry) => entry.branch === result.branch));

    const again = await fetch(`${server.baseUrl}/api/projects/pull-request`, {
      method: "POST",
      headers: auth,
      body: JSON.stringify({ title: "Add web project" }),
    });
    assert.equal(again.status, 400);
    assert.deepEqual(await again.json(), { error: "no_changes" });
  } finally {
    await server.close();
  }
});
