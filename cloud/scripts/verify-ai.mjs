import { FALLBACK_CHAIN, runAiFallback } from "../src/ai.ts";
import { loadConfig } from "../src/config.ts";

/**
 * Live AI verification for Phase 9.
 *
 * With provider keys configured in the environment, this sends a real request through the
 * configured fallback chain and reports only the winning model and attempt outcomes.
 * OpenRouter is primary; OpenCode HTTP models require OPENCODE_BASE_URL. The coding CLI's
 * free models run anonymously; OPENCODE_API_KEY is optional for Zen account models.
 * Without a usable provider, it reports BLOCKED and never invents a successful provider call.
 *
 * No prompt content, response content, key, token or Authorization header is printed.
 */
const requireLive = process.argv.includes("--require-live") || process.env.REQUIRE_LIVE === "1";
delete process.env.CLOUD_AI_STUB;

const config = loadConfig();
const chain = FALLBACK_CHAIN.map((candidate) => candidate.id);
const blockers = [];
const openCodeHttpReady = config.openCodeApiKey && config.openCodeBaseUrlSet;
if (!openCodeHttpReady && !config.openRouterApiKey) {
  blockers.push(config.openCodeApiKey
    ? "OPENCODE_BASE_URL is not set; OpenCode HTTP fallback is unavailable"
    : "no AI provider key is configured");
}

let report;
if (blockers.length) {
  report = { status: "BLOCKED", verified: false, blockers, chain };
} else {
  try {
    const result = await runAiFallback({
      messages: [{ role: "user", content: "Reply with exactly OK" }],
    });
    report = {
      status: "VERIFIED",
      verified: true,
      model: result.model,
      contentLength: result.content.length,
      finishReason: result.finishReason,
      attempts: result.attempts.map((attempt) => ({ model: attempt.model, finishReason: attempt.finishReason })),
      chain,
    };
  } catch {
    report = {
      status: "FAILED",
      verified: false,
      blockers: ["live provider fallback exhausted"],
      chain,
    };
  }
}

console.log(JSON.stringify(report, null, 2));
if (requireLive && !report.verified) process.exitCode = 1;
