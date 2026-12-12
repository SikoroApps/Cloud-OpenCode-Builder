import { test } from "node:test";
import assert from "node:assert/strict";
import { FALLBACK_CHAIN, OPENCODE_FREE_MODELS, OPENROUTER_FREE_MODELS, runAiFallback, isEligibleError } from "../src/ai.ts";

test("fallback chain starts with OpenRouter and includes all eleven OpenCode free models", () => {
  assert.deepEqual(FALLBACK_CHAIN.slice(0, 2).map((candidate) => candidate.id), [
    "openrouter/google/gemma-4-26b-a4b-it:free",
    "openrouter/nvidia/nemotron-3.5-super-vl:free",
  ]);
  assert.deepEqual(OPENROUTER_FREE_MODELS.map((candidate) => candidate.id), [
    "openrouter/google/gemma-4-26b-a4b-it:free",
    "openrouter/nvidia/nemotron-3.5-super-vl:free",
  ]);
  assert.deepEqual(OPENCODE_FREE_MODELS.map((candidate) => candidate.id), [
    "opencode/big-pickle",
    "opencode/beam-free",
    "opencode/deepseek-v4.1-flash-free",
    "opencode/flint-40b-free",
    "opencode/hy4-flash-free",
    "opencode/iceman-free",
    "opencode/longcat-2.5-free",
    "opencode/mimo-v2.6-flash-free",
    "opencode/nemotron-3.5-lightning-free",
    "opencode/nemotron-3.5-super-vl-free",
    "opencode/tidepool-alpha-free",
  ]);
  assert.deepEqual(FALLBACK_CHAIN.slice(2).map((candidate) => candidate.id), OPENCODE_FREE_MODELS.map((candidate) => candidate.id));
});


test("automatic switching tries OpenRouter first and then every OpenCode model", async () => {
  const calls: string[] = [];
  const result = await runAiFallback({
    messages: [{ role: "user", content: "Hello" }],
    backoffMs: 0,
    providerFor: (candidate) => ({
      complete: async () => {
        calls.push(candidate.id);
        if (candidate.kind === "openrouter") {
          return { error: { message: "temporarily unavailable", status: 503, kind: "unavailable" } };
        }
        return { result: { content: "OPENCODE_RECOVERED", finishReason: "stop" } };
      },
    }),
  });
  assert.equal(calls.length, 3);
  assert.deepEqual(calls.slice(0, 2), OPENROUTER_FREE_MODELS.map((candidate) => candidate.id));
  assert.equal(calls[2], "opencode/big-pickle");
  assert.equal(result.model, calls[2]);
  assert.equal(result.content, "OPENCODE_RECOVERED");
});

test("eligible errors include rate limit and temporary server errors", () => {
  assert.equal(isEligibleError({ status: 429 }), true);
  assert.equal(isEligibleError({ status: 402 }), true);
  assert.equal(isEligibleError({ status: 500 }), true);
  assert.equal(isEligibleError({ status: 404 }), true);
});

test("fallback switches to the next model after an eligible error", async () => {
  const calls: string[] = [];
  const result = await runAiFallback({
    messages: [{ role: "user", content: "Reply with exactly FALLBACK_OK" }],
    providerFor: (candidate) => ({
      complete: async () => {
        calls.push(candidate.id);
        if (candidate.id === FALLBACK_CHAIN[0].id) {
          return { error: { message: "free usage limit reached", status: 429, kind: "rate_limit" } };
        }
        return { result: { content: "FALLBACK_OK", finishReason: "stop" } };
      },
    }),
  });
  assert.equal(result.model, FALLBACK_CHAIN[1].id);
  assert.equal(result.content, "FALLBACK_OK");
  assert.equal(calls.length, 2);
});

test("fallback stops after a non-eligible error", async () => {
  let calls = 0;
  await assert.rejects(
    runAiFallback({
      messages: [{ role: "user", content: "Hello" }],
      maxAttempts: 5,
      providerFor: (candidate) => ({
        complete: async () => {
          calls += 1;
          return { error: { message: "bad request", status: 400, kind: "bad_request" } };
        },
      }),
    }),
    (error: any) => error.name === "AiModelFallbackError",
  );
  assert.equal(calls, 1);
});

test("a rejected provider promise still tries the next model", async () => {
  const calls: string[] = [];
  const result = await runAiFallback({
    messages: [{ role: "user", content: "Hello" }],
    backoffMs: 0,
    providerFor: (candidate) => ({
      complete: async () => {
        calls.push(candidate.id);
        if (calls.length === 1) throw new TypeError("fetch failed");
        return { result: { content: "TRANSPORT_RECOVERED", finishReason: "stop" } };
      },
    }),
  });
  assert.equal(result.content, "TRANSPORT_RECOVERED");
  assert.deepEqual(calls, [FALLBACK_CHAIN[0].id, FALLBACK_CHAIN[1].id]);
});

test("transport rejections across the whole chain are bounded and exhaust", async () => {
  let calls = 0;
  let sawSignal = false;
  await assert.rejects(
    runAiFallback({
      messages: [{ role: "user", content: "Hello" }],
      backoffMs: 0,
      providerFor: () => ({
        complete: async ({ signal }) => {
          calls += 1;
          sawSignal = Boolean(signal?.aborted === false);
          throw new Error("network down");
        },
      }),
    }),
    (error: any) => error.name === "AiModelFallbackError",
  );
  assert.equal(calls, FALLBACK_CHAIN.length);
  assert.equal(sawSignal, true);
});

test("real provider adapters recover through OpenCode after controlled OpenRouter rate limits", async () => {
  const originalFetch = globalThis.fetch;
  const originalOpenCodeKey = process.env.OPENCODE_API_KEY;
  const originalOpenRouterKey = process.env.OPENROUTER_API_KEY;
  const originalOpenCodeBaseUrl = process.env.OPENCODE_BASE_URL;
  const calls: string[] = [];
  process.env.OPENCODE_API_KEY = "test-opencode-key";
  process.env.OPENROUTER_API_KEY = "test-openrouter-key";
  process.env.OPENCODE_BASE_URL = "http://127.0.0.1:49374";
  globalThis.fetch = (async (input: any) => {
    const url = String(input);
    calls.push(url);
    if (url.endsWith("/api/v1/models")) {
      return new Response(JSON.stringify({ data: [] }), { status: 200, headers: { "Content-Type": "application/json" } });
    }
    if (url.endsWith("/api/v1/chat/completions")) {
      return new Response(JSON.stringify({ error: { message: "free usage limit reached" } }), {
        status: 429,
        headers: { "Content-Type": "application/json" },
      });
    }
    if (url.endsWith("/api/experimental/generate/text")) {
      return new Response(JSON.stringify({ data: { content: "OPENCODE_RECOVERED", finishReason: "stop" } }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }
    throw new Error(`unexpected request ${url}`);
  }) as typeof fetch;

  try {
    const result = await runAiFallback({
      messages: [{ role: "user", content: "Reply with exactly OPENCODE_RECOVERED" }],
      backoffMs: 0,
    });
    assert.equal(result.model, "opencode/big-pickle");
    assert.equal(result.content, "OPENCODE_RECOVERED");
    assert.equal(result.attempts.length, 3);
    assert.equal(result.attempts.slice(0, 2).every((attempt) => attempt.finishReason === "error"), true);
    assert.equal(calls.filter((url) => url.endsWith("/api/v1/chat/completions")).length, 2);
    assert.equal(calls.filter((url) => url.endsWith("/api/experimental/generate/text")).length, 1);
  } finally {
    globalThis.fetch = originalFetch;
    if (originalOpenCodeKey === undefined) delete process.env.OPENCODE_API_KEY;
    else process.env.OPENCODE_API_KEY = originalOpenCodeKey;
    if (originalOpenRouterKey === undefined) delete process.env.OPENROUTER_API_KEY;
    else process.env.OPENROUTER_API_KEY = originalOpenRouterKey;
    if (originalOpenCodeBaseUrl === undefined) delete process.env.OPENCODE_BASE_URL;
    else process.env.OPENCODE_BASE_URL = originalOpenCodeBaseUrl;
  }
});

test("fallback exhausts after the configured chain length", async () => {
  let calls = 0;
  await assert.rejects(
    runAiFallback({
      messages: [{ role: "user", content: "Hello" }],
      backoffMs: 0,
      providerFor: (candidate) => ({
        complete: async () => {
          calls += 1;
          return { error: { message: "rate limit", status: 429, kind: "rate_limit" } };
        },
      }),
    }),
    (error: any) => error.name === "AiModelFallbackError",
  );
  assert.equal(calls, FALLBACK_CHAIN.length);
});
