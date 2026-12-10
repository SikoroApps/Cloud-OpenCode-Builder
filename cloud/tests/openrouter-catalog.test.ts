import { test } from "node:test";
import assert from "node:assert/strict";
import { discoverOpenRouterFreeModels } from "../src/providers/openrouter.ts";

function jsonResponse(data: unknown, ok = true) {
  return { ok, json: async () => data } as Response;
}

test("discovers at most twelve zero-priced OpenRouter free chat models", async () => {
  const rows = [
    { id: "provider/paid", pricing: { prompt: "0.0001", completion: "0.0001" } },
    { id: "provider/free-a:free", pricing: { prompt: "0", completion: "0" } },
    { id: "provider/free-b:free", pricing: { prompt: 0, completion: 0 } },
    { id: "provider/free-a:free", pricing: { prompt: "0", completion: "0" } },
    { id: "provider/unknown:free", pricing: { prompt: "0", completion: "0.0001" } },
    ...Array.from({ length: 15 }, (_, index) => ({ id: `provider/free-${index}:free`, pricing: { prompt: "0", completion: "0" } })),
  ];
  let requested = "";
  const result = await discoverOpenRouterFreeModels({
    apiKey: "test-key",
    fetchImpl: async (url, init) => {
      requested = String(url);
      assert.equal(new Headers(init?.headers).get("Authorization"), "Bearer test-key");
      return jsonResponse({ data: rows });
    },
  });
  assert.equal(requested, "https://openrouter.ai/api/v1/models");
  assert.equal(result.length, 12);
  assert.equal(result[0].id, "openrouter/provider/free-a:free");
  assert.equal(result[1].id, "openrouter/provider/free-b:free");
  assert.equal(new Set(result.map((model) => model.id)).size, 12);
  assert.equal(result.every((model) => model.kind === "openrouter" && model.modelID.endsWith(":free")), true);
});

test("returns no discovered models when no API key is configured", async () => {
  assert.deepEqual(await discoverOpenRouterFreeModels({ apiKey: "" }), []);
});

test("catalog HTTP failures safely preserve the static fallback path", async () => {
  const result = await discoverOpenRouterFreeModels({
    apiKey: "test-key",
    fetchImpl: async () => jsonResponse({}, false),
  });
  assert.deepEqual(result, []);
});

test("catalog network failures safely preserve the static fallback path", async () => {
  const result = await discoverOpenRouterFreeModels({
    apiKey: "test-key",
    fetchImpl: async () => { throw new Error("network unavailable"); },
  });
  assert.deepEqual(result, []);
});
