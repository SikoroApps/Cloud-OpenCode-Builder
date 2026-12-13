import { randomUUID } from "node:crypto";
import type { IncomingMessage, ServerResponse } from "node:http";
import { isAllowedChatModel, runAiFallbackStreaming } from "./ai.ts";
import {
  appendChatMessage,
  buildMessagesForAi,
  ensureConversation,
  getChatHistory,
  type ChatAttachment,
  type WebSearchContext,
} from "./chat.ts";
import * as db from "./db.ts";
import type { WebSearchService } from "./web-search.ts";

interface ActiveStream {
  userId: string;
  controller: AbortController;
}

const activeStreams = new Map<string, ActiveStream>();

export function stopActiveChatStream(userId: string, requestId: string): boolean {
  const active = activeStreams.get(requestId);
  if (!active || active.userId !== userId) return false;
  active.controller.abort();
  return true;
}

export function stopAllChatStreamsForUser(userId: string): void {
  for (const [id, active] of activeStreams) {
    if (active.userId === userId) {
      active.controller.abort();
      activeStreams.delete(id);
    }
  }
}

function writeEvent(res: ServerResponse, event: string, data: unknown): void {
  if (res.writableEnded || res.destroyed) return;
  try {
    res.write(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
  } catch {
    // The client disconnected; the abort handler will stop the provider.
  }
}

function normalizeAttachments(raw: unknown): ChatAttachment[] {
  if (!Array.isArray(raw)) return [];
  let total = 0;
  const result: ChatAttachment[] = [];
  for (const item of raw.slice(0, 10)) {
    if (!item || typeof item !== "object") continue;
    const value = item as any;
    const content = typeof value.content === "string" ? value.content : undefined;
    if (content) total += content.length;
    if (total > 400_000) throw new Error("attachments_too_large");
    result.push({
      name: String(value.name || "attachment").slice(0, 200),
      type: value.type ? String(value.type).slice(0, 120) : undefined,
      content: content?.slice(0, 120_000),
      imageId: value.imageId ? String(value.imageId) : undefined,
      analysis: typeof value.analysis === "string" ? value.analysis.slice(0, 20_000) : undefined,
    });
  }
  return result;
}

export interface ChatStreamInput {
  userId: string;
  conversationId?: string;
  content: string;
  webSearch?: boolean;
  model?: string | null;
  customInstructions?: string | null;
  attachments?: unknown;
  projectId?: string | null;
  webSearchService?: WebSearchService;
}

export async function handleChatStream(
  req: IncomingMessage,
  res: ServerResponse,
  input: ChatStreamInput,
): Promise<void> {
  const conversationId = String(input.conversationId || randomUUID()).slice(0, 200);
  const content = String(input.content || "").trim();
  if (!content || content.length > 20_000) {
    res.writeHead(400, { "Content-Type": "application/json", "Cache-Control": "no-store" });
    res.end(JSON.stringify({ error: "invalid_request" }));
    return;
  }
  if (input.model && !isAllowedChatModel(input.model)) {
    res.writeHead(400, { "Content-Type": "application/json", "Cache-Control": "no-store" });
    res.end(JSON.stringify({ error: "model_not_allowed" }));
    return;
  }
  let attachments: ChatAttachment[];
  try {
    attachments = normalizeAttachments(input.attachments);
  } catch {
    res.writeHead(413, { "Content-Type": "application/json", "Cache-Control": "no-store" });
    res.end(JSON.stringify({ error: "attachments_too_large" }));
    return;
  }

  ensureConversation({
    userId: input.userId,
    conversationId,
    titleHint: content,
    projectId: input.projectId ?? null,
    model: input.model ?? null,
    customInstructions: input.customInstructions ?? null,
  });

  let search: WebSearchContext | undefined;
  if (input.webSearch) {
    try {
      const service = input.webSearchService;
      if (service) {
        const result = await service.search({ query: content, limit: 5 });
        search = { query: result.query, results: result.results };
      }
    } catch {
      // A failed search must not prevent the chat turn; the assistant answers without citations.
    }
  }

  const userMessage = appendChatMessage({
    userId: input.userId,
    sessionKey: conversationId,
    role: "user",
    content,
    model: null,
    now: Date.now(),
    attachments,
  });
  db.touchConversation(input.userId, conversationId, Date.now());
  const history = getChatHistory(input.userId, conversationId, 200);
  const messages = buildMessagesForAi({
    history,
    customInstructions: input.customInstructions,
    search,
    attachments,
  });

  const requestId = randomUUID();
  const controller = new AbortController();
  activeStreams.set(requestId, { userId: input.userId, controller });

  res.writeHead(200, {
    "Content-Type": "text/event-stream; charset=utf-8",
    "Cache-Control": "no-cache, no-transform",
    Connection: "keep-alive",
    "X-Accel-Buffering": "no",
  });
  res.flushHeaders?.();
  writeEvent(res, "meta", {
    requestId,
    conversationId,
    userMessage,
    webSearch: search ? { query: search.query, results: search.results } : null,
  });

  const keepAlive = setInterval(() => {
    if (!res.writableEnded && !res.destroyed) res.write(": keep-alive\n\n");
  }, 15_000);
  let contentOut = "";
  let finishReason = "stop";
  let model = input.model || null;
  res.on("close", () => {
    if (!res.writableEnded) controller.abort();
  });

  try {
    const ai = await runAiFallbackStreaming({
      messages,
      signal: controller.signal,
      preferredModel: input.model,
      onDelta: (delta) => {
        contentOut += delta;
        writeEvent(res, "delta", { content: delta });
      },
    });
    model = ai.model;
    finishReason = ai.finishReason;
    const assistantMessage = appendChatMessage({
      userId: input.userId,
      sessionKey: conversationId,
      role: "assistant",
      content: ai.content,
      model: ai.model,
      now: Date.now(),
    });
    db.touchConversation(input.userId, conversationId, Date.now(), ai.model);
    writeEvent(res, "done", {
      requestId,
      conversationId,
      assistantMessage,
      model: ai.model,
      finishReason: ai.finishReason,
      attempts: ai.attempts.map((attempt) => ({ model: attempt.model, finishReason: attempt.finishReason })),
      stopped: false,
    });
  } catch (error: any) {
    const stopped = controller.signal.aborted || error?.kind === "stopped";
    if (contentOut) {
      const assistantMessage = appendChatMessage({
        userId: input.userId,
        sessionKey: conversationId,
        role: "assistant",
        content: contentOut,
        model,
        now: Date.now(),
      });
      db.touchConversation(input.userId, conversationId, Date.now(), model);
      writeEvent(res, "done", {
        requestId,
        conversationId,
        assistantMessage,
        model,
        finishReason: stopped ? "stopped" : "interrupted",
        attempts: [],
        stopped,
      });
    } else {
      writeEvent(res, "error", {
        requestId,
        conversationId,
        error: stopped ? "stopped" : (error?.name === "AiModelFallbackError" ? "ai_fallback_exhausted" : "chat_failed"),
        message: stopped ? "Generation stopped" : "The free AI models are unavailable; try again.",
      });
    }
  } finally {
    clearInterval(keepAlive);
    activeStreams.delete(requestId);
    if (!res.writableEnded) res.end();
  }
}
