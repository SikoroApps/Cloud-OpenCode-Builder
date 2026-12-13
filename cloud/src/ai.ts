import type { AiAttemptResult, AiError, AiRunResult, FallbackCandidate } from "./types.ts";
import { createOpenCodeProvider } from "./providers/opencode.ts";
import { createOpenRouterProvider, discoverOpenRouterFreeModels } from "./providers/openrouter.ts";

export const OPENROUTER_FREE_MODELS: FallbackCandidate[] = [
  { id: "openrouter/google/gemma-4-26b-a4b-it:free", kind: "openrouter", providerID: "openrouter", modelID: "google/gemma-4-26b-a4b-it:free" },
  { id: "openrouter/nvidia/nemotron-3.5-super-vl:free", kind: "openrouter", providerID: "openrouter", modelID: "nvidia/nemotron-3.5-super-vl:free" },
];

export const OPENCODE_FREE_MODELS: FallbackCandidate[] = (() => {
  const configured = (process.env.OPENCODE_MODELS || "")
    .split(",")
    .map((value) => value.trim().replace(/^opencode\//, ""))
    .filter(Boolean);
  const modelIDs = configured.length
    ? configured
    : [
        "big-pickle",
        "beam-free",
        "deepseek-v4.1-flash-free",
        "flint-40b-free",
        "hy4-flash-free",
        "iceman-free",
        "longcat-2.5-free",
        "mimo-v2.6-flash-free",
        "nemotron-3.5-lightning-free",
        "nemotron-3.5-super-vl-free",
        "tidepool-alpha-free",
      ];
  return modelIDs.map((modelID) => ({
    id: `opencode/${modelID}`,
    kind: "opencode",
    providerID: "opencode",
    modelID,
  }));
})();

// OpenRouter is the primary AI provider. OpenCode Zen models remain available as
// a secondary AI path and as the coding CLI's own model catalog.
export const FALLBACK_CHAIN: FallbackCandidate[] = [
  ...OPENROUTER_FREE_MODELS,
  ...OPENCODE_FREE_MODELS,
];

// 404 is included because provider model catalogs change; a missing model must
// advance to the next candidate instead of stopping the chain.
const ELIGIBLE_STATUS_CODES = new Set([401, 402, 404, 429, 500, 502, 503, 504]);
const DEFAULT_ATTEMPT_TIMEOUT_MS = 20_000;
const DEFAULT_BACKOFF_MS = 100;
const MAX_BACKOFF_MS = 800;

export function isEligibleError(error: AiError): boolean {
  if (typeof error?.status === "number") return ELIGIBLE_STATUS_CODES.has(error.status);
  const kind = String(error?.kind || error?.name || "").toLowerCase();
  return ["rate_limit", "quota", "unauthorized", "auth", "unavailable", "timeout", "overloaded", "service_unavailable", "temporary", "ai_fallback_exhausted"].includes(kind);
}

export interface AiCompletionOutcome {
  result?: { content: string; finishReason: string };
  error?: AiError;
}

export interface AiStreamOutcome {
  result?: { content: string; finishReason: string };
  error?: AiError;
}

export function candidateForModel(model: string | null | undefined): FallbackCandidate | null {
  const id = String(model || "").trim();
  if (!id) return null;
  const known = [...OPENROUTER_FREE_MODELS, ...OPENCODE_FREE_MODELS].find((candidate) => candidate.id === id);
  if (known) return known;
  // OpenRouter's free tier is explicitly marked with the `:free` suffix. Never
  // infer a paid model from a caller-supplied identifier.
  if (id.startsWith("openrouter/") && id.endsWith(":free")) {
    const modelID = id.slice("openrouter/".length);
    if (modelID.length > 3 && !/\s/.test(modelID)) {
      return { id, kind: "openrouter", providerID: "openrouter", modelID };
    }
  }
  return null;
}

export function isAllowedChatModel(model: string | null | undefined): boolean {
  return !model || candidateForModel(model) !== null;
}

export function createAiProvider(candidate: FallbackCandidate, maxTokens?: number): {
  complete(input: { candidate: FallbackCandidate; messages: { role: string; content: string }[]; signal?: AbortSignal }): Promise<AiCompletionOutcome>;
  stream?(input: {
    candidate: FallbackCandidate;
    messages: { role: string; content: string }[];
    signal?: AbortSignal;
    onDelta: (delta: string) => void;
  }): Promise<AiStreamOutcome>;
} {
  return candidate.kind === "openrouter"
    ? createOpenRouterProvider({ maxTokens })
    : createOpenCodeProvider();
}

export async function runAiFallback(input: {
  messages: { role: string; content: string }[];
  signal?: AbortSignal;
  maxAttempts?: number;
  providerFor?: (candidate: FallbackCandidate) => ReturnType<typeof createAiProvider>;
  /** Injectable for deterministic tests; production uses bounded exponential backoff. */
  backoffMs?: number;
  attemptTimeoutMs?: number;
  maxTokens?: number;
  /** Free model chosen by the user. It is tried first, then the normal free chain. */
  preferredModel?: string | null;
}): Promise<AiRunResult> {
  if (process.env.CLOUD_AI_STUB === "1") {
    const lastUser = [...input.messages].reverse().find((message) => message.role === "user");
    return {
      model: "stub/local-test",
      content: `STUB:${lastUser?.content ?? ""}`,
      finishReason: "stop",
      attempts: [],
    };
  }
  const discoveredOpenRouter = input.providerFor ? [] : await discoverOpenRouterFreeModels();
  const baseChain = [
    ...OPENROUTER_FREE_MODELS,
    ...discoveredOpenRouter.filter((candidate) => !OPENROUTER_FREE_MODELS.some((existing) => existing.id === candidate.id)),
    ...OPENCODE_FREE_MODELS,
  ];
  const preferred = candidateForModel(input.preferredModel);
  const fallbackChain = preferred
    ? [preferred, ...baseChain.filter((candidate) => candidate.id !== preferred.id)]
    : baseChain;
  const maxAttempts = Math.max(1, Math.min(input.maxAttempts ?? fallbackChain.length, fallbackChain.length));
  const attempts: AiAttemptResult[] = [];
  const providerFor = input.providerFor ?? ((candidate: FallbackCandidate) => createAiProvider(candidate, input.maxTokens));

  const backoffMs = Math.max(0, input.backoffMs ?? DEFAULT_BACKOFF_MS);
  const attemptTimeoutMs = Math.max(1, input.attemptTimeoutMs ?? DEFAULT_ATTEMPT_TIMEOUT_MS);

  for (let index = 0; index < maxAttempts; index += 1) {
    if (input.signal?.aborted) break;
    const candidate = fallbackChain[index];
    const timeout = AbortSignal.timeout(attemptTimeoutMs);
    const signal = input.signal ? AbortSignal.any([input.signal, timeout]) : timeout;
    let error: AiError | undefined;
    let outcome: Awaited<ReturnType<ReturnType<typeof createAiProvider>["complete"]>> | undefined;
    try {
      outcome = await providerFor(candidate).complete({ candidate, messages: input.messages, signal });
    } catch (thrown) {
      // Transport rejections must not abort the fallback chain.
      error = {
        message: thrown instanceof Error ? thrown.name : "provider_transport_error",
        kind: "unavailable",
        status: 503,
      } as AiError;
    }
    if (outcome?.result) {
      const attempt: AiAttemptResult = { model: candidate.id, content: outcome.result.content, finishReason: outcome.result.finishReason };
      attempts.push(attempt);
      return { model: candidate.id, content: outcome.result.content, finishReason: outcome.result.finishReason, attempts };
    }
    attempts.push({ model: candidate.id, content: "", finishReason: "error" });
    error = (outcome?.error as AiError | undefined) ?? error;
    const next = fallbackChain[index + 1];
    if (!next || !isEligibleError(error as AiError) || input.signal?.aborted) break;
    const delay = Math.min(MAX_BACKOFF_MS, backoffMs * 2 ** index);
    if (delay > 0) await new Promise((resolve) => setTimeout(resolve, delay));
  }

  const fallbackError: AiError = { message: "ai_fallback_exhausted", status: 503, kind: "ai_fallback_exhausted", attempts };
  throw Object.assign(new Error("AI model fallback exhausted"), { name: "AiModelFallbackError", ...fallbackError });
}

export async function runAiFallbackStreaming(input: {
  messages: { role: string; content: string }[];
  signal?: AbortSignal;
  preferredModel?: string | null;
  onDelta: (delta: string) => void;
  maxTokens?: number;
  attemptTimeoutMs?: number;
}): Promise<AiRunResult> {
  if (process.env.CLOUD_AI_STUB === "1") {
    const lastUser = [...input.messages].reverse().find((message) => message.role === "user");
    const content = `STUB:${lastUser?.content ?? ""}`;
    input.onDelta(content);
    return { model: "stub/local-test", content, finishReason: "stop", attempts: [] };
  }

  const discoveredOpenRouter = await discoverOpenRouterFreeModels();
  const baseChain = [
    ...OPENROUTER_FREE_MODELS,
    ...discoveredOpenRouter.filter((candidate) => !OPENROUTER_FREE_MODELS.some((existing) => existing.id === candidate.id)),
    ...OPENCODE_FREE_MODELS,
  ];
  const preferred = candidateForModel(input.preferredModel);
  const chain = preferred ? [preferred, ...baseChain.filter((candidate) => candidate.id !== preferred.id)] : baseChain;
  const attemptTimeoutMs = Math.max(1, input.attemptTimeoutMs ?? 180_000);
  const attempts: AiAttemptResult[] = [];

  for (const candidate of chain) {
    if (input.signal?.aborted) {
      throw Object.assign(new Error("generation stopped"), { name: "AiGenerationStopped", kind: "stopped", status: 499, attempts });
    }
    const timeout = AbortSignal.timeout(attemptTimeoutMs);
    const signal = input.signal ? AbortSignal.any([input.signal, timeout]) : timeout;
    const provider = createAiProvider(candidate, input.maxTokens);
    let emitted = false;
    const onDelta = (delta: string) => {
      if (!delta) return;
      emitted = true;
      input.onDelta(delta);
    };
    try {
      const outcome = provider.stream
        ? await provider.stream({ candidate, messages: input.messages, signal, onDelta })
        : await provider.complete({ candidate, messages: input.messages, signal }).then((result) => {
            if (result.result) onDelta(result.result.content);
            return result;
          });
      if (outcome.result) {
        attempts.push({ model: candidate.id, content: outcome.result.content, finishReason: outcome.result.finishReason });
        return { model: candidate.id, content: outcome.result.content, finishReason: outcome.result.finishReason, attempts };
      }
      attempts.push({ model: candidate.id, content: "", finishReason: "error" });
      if (emitted) {
        throw Object.assign(new Error("AI stream failed after content was emitted"), {
          name: "AiStreamInterrupted",
          kind: "stream_interrupted",
          status: 502,
          attempts,
        });
      }
      if (!isEligibleError(outcome.error as AiError) || input.signal?.aborted) break;
    } catch (error) {
      if (input.signal?.aborted) {
        throw Object.assign(new Error("generation stopped"), { name: "AiGenerationStopped", kind: "stopped", status: 499, attempts });
      }
      if (emitted) {
        throw Object.assign(new Error("AI stream failed after content was emitted"), {
          name: "AiStreamInterrupted",
          kind: "stream_interrupted",
          status: 502,
          attempts,
          cause: error,
        });
      }
      attempts.push({ model: candidate.id, content: "", finishReason: "error" });
    }
  }

  const fallbackError: AiError = { message: "ai_fallback_exhausted", status: 503, kind: "ai_fallback_exhausted", attempts };
  throw Object.assign(new Error("AI model fallback exhausted"), { name: "AiModelFallbackError", ...fallbackError });
}
