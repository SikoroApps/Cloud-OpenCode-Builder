import { test } from "node:test";
import assert from "node:assert/strict";
import { dispatchCloudTask } from "../src/dispatch.ts";

test("dispatch uses an explicit user token when no server dispatch secret is configured", async () => {
  const originalFetch = globalThis.fetch;
  const originalToken = process.env.CLOUD_WORKER_DISPATCH_TOKEN;
  const originalRepo = process.env.CLOUD_WORKER_REPO;
  let authorization = "";
  let body = "";
  globalThis.fetch = (async (_url: string | URL | Request, init?: RequestInit) => {
    authorization = String(new Headers(init?.headers).get("authorization") || "");
    body = String(init?.body || "");
    return new Response(null, { status: 204 });
  }) as typeof fetch;
  process.env.CLOUD_WORKER_DISPATCH_TOKEN = "";
  process.env.CLOUD_WORKER_REPO = "SikoroApps/Cloud-OpenCode-Builder";
  try {
    const result = await dispatchCloudTask("task-1", { token: "user-oauth-token" });
    assert.deepEqual(result, { ok: true, status: 204 });
    assert.equal(authorization, "Bearer user-oauth-token");
    assert.match(body, /"event_type":"cloud-task"/);
    assert.match(body, /"taskId":"task-1"/);
  } finally {
    globalThis.fetch = originalFetch;
    if (originalToken === undefined) delete process.env.CLOUD_WORKER_DISPATCH_TOKEN;
    else process.env.CLOUD_WORKER_DISPATCH_TOKEN = originalToken;
    if (originalRepo === undefined) delete process.env.CLOUD_WORKER_REPO;
    else process.env.CLOUD_WORKER_REPO = originalRepo;
  }
});
