import type { FallbackCandidate } from "../types.ts";
import { loadConfig } from "../config.ts";

export interface OpenRouterProviderOptions {
  apiKey?: string;
  appUrl?: string;
  appName?: string;
  fetchImpl?: typeof fetch;
  maxTokens?: number;
}

export interface OpenRouterCatalogOptions {
  apiKey?: string;
  fetchImpl?: typeof fetch;
  limit?: number;
}

export async function discoverOpenRouterFreeModels(options: OpenRouterCatalogOptions = {}): Promise<FallbackCandidate[]> {
  const config = loadConfig();
  const apiKey = options.apiKey !== undefined ? options.apiKey : config.openRouterApiKey;
  if (!apiKey) return [];
  const fetchImpl = options.fetchImpl || fetch;
  const limit = Math.max(0, Math.min(options.limit ?? 12, 12));
  if (limit === 0) return [];

  try {
    const response = await fetchImpl("https://openrouter.ai/api/v1/models", {
      method: "GET",
      signal: AbortSignal.timeout(8_000),
      headers: { Authorization: `Bearer ${apiKey}` },
    });
    if (!response.ok) return [];
    const body = await response.json().catch(() => ({})) as { data?: Array<{ id?: unknown; pricing?: { prompt?: unknown; completion?: unknown } }> };
    const seen = new Set<string>();
    const candidates: FallbackCandidate[] = [];
    for (const model of body.data ?? []) {
      const id = typeof model.id === "string" ? model.id : "";
      const prompt = Number(model.pricing?.prompt);
      const completion = Number(model.pricing?.completion);
      if (!id.endsWith(":free") || !Number.isFinite(prompt) || !Number.isFinite(completion) || prompt !== 0 || completion !== 0 || seen.has(id)) continue;
      seen.add(id);
      candidates.push({ id: `openrouter/${id}`, kind: "openrouter", providerID: "openrouter", modelID: id });
      if (candidates.length >= limit) break;
    }
    return candidates;
  } catch {
    // Catalog discovery is an enhancement; the stable fallback chain remains usable offline.
    return [];
  }
}

export function createOpenRouterProvider(options: OpenRouterProviderOptions = {}): {
  complete(input: { candidate: FallbackCandidate; messages: { role: string; content: string }[]; signal?: AbortSignal }): Promise<{ result: { content: string; finishReason: string } } | { error: { message: string; status?: number; kind?: string } }>;
} {
  const config = loadConfig();
  const apiKey = options.apiKey !== undefined ? options.apiKey : config.openRouterApiKey;
  const appUrl = options.appUrl !== undefined ? options.appUrl : config.baseUrl;
  const appName = options.appName || "Cloud OpenCode Builder";
  const fetchImpl = options.fetchImpl || fetch;
  const maxTokens = Math.max(256, Math.min(Number(options.maxTokens ?? 1024), 32_768));

  return {
    async complete({ candidate, messages, signal }) {
      if (!apiKey) {
        return { error: { message: "openrouter_api_key_not_configured", status: 401, kind: "unauthorized" } };
      }
      const response = await fetchImpl("https://openrouter.ai/api/v1/chat/completions", {
        method: "POST",
        signal,
        headers: {
          Authorization: `Bearer ${apiKey}`,
          "Content-Type": "application/json",
          "HTTP-Referer": appUrl,
          "X-Title": appName,
        },
        body: JSON.stringify({
          model: candidate.modelID,
          messages: messages.map((message) => ({
            role: message.role === "assistant" ? "assistant" : message.role === "system" ? "system" : "user",
            content: message.content,
          })),
          max_tokens: maxTokens,
        }),
      });
      const body = (await response.json().catch(() => ({}))) as any;
      if (!response.ok) {
        const error: { message: string; status?: number; kind?: string } = {
          message: String(body?.error?.message || body?.message || "openrouter_provider_error"),
          status: response.status,
          kind: String(body?.error?.code || body?.error?.type || "provider_error"),
        };
        return { error };
      }
      const content = String(body?.choices?.[0]?.message?.content ?? "");
      const finishReason = String(body?.choices?.[0]?.finish_reason ?? "stop");
      return { result: { content, finishReason } };
    },
  };
}
