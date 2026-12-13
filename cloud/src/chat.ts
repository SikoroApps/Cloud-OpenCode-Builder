import { randomUUID } from "node:crypto";
import type { ChatMessage } from "./types.ts";
import * as db from "./db.ts";
import { isAllowedChatModel, runAiFallback } from "./ai.ts";

export interface ChatAttachment {
  name: string;
  type?: string;
  content?: string;
  imageId?: string;
  analysis?: string;
}

export interface ConversationSummary {
  id: string;
  title: string;
  projectId: string | null;
  model: string | null;
  customInstructions: string | null;
  pinned: boolean;
  messageCount: number;
  createdAt: number;
  updatedAt: number;
  lastMessageAt: number;
}

export interface ConversationDetail extends ConversationSummary {
  messages: ChatMessage[];
}

export interface WebSearchContext {
  query: string;
  results: { title: string; url: string; snippet: string }[];
}

function parseAttachments(raw: unknown): ChatAttachment[] {
  if (!raw) return [];
  try {
    const value = typeof raw === "string" ? JSON.parse(raw) : raw;
    if (!Array.isArray(value)) return [];
    return value
      .filter((item) => item && typeof item === "object")
      .map((item: any) => ({
        name: String(item.name || "attachment").slice(0, 200),
        type: item.type ? String(item.type).slice(0, 120) : undefined,
        content: typeof item.content === "string" ? item.content : undefined,
        imageId: item.imageId ? String(item.imageId) : undefined,
        analysis: typeof item.analysis === "string" ? item.analysis : undefined,
      }));
  } catch {
    return [];
  }
}

function messageFromRow(row: any): ChatMessage {
  return {
    id: Number(row.id),
    userId: String(row.userId),
    sessionKey: String(row.sessionKey),
    role: String(row.role) as "user" | "assistant",
    content: String(row.content),
    model: row.model ? String(row.model) : null,
    attachments: parseAttachments(row.attachments),
    createdAt: Number(row.createdAt),
    updatedAt: Number(row.updatedAt),
  };
}

export function conversationTitleFromContent(content: string): string {
  const plain = String(content || "")
    .replace(/```[\s\S]*?```/g, " code ")
    .replace(/[#>*_`~\[\]()]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
  if (!plain) return "New conversation";
  return plain.length > 64 ? `${plain.slice(0, 61)}…` : plain;
}

function summaryFromRow(row: any, messageCount?: number): ConversationSummary {
  return {
    id: String(row.id),
    title: String(row.title || "New conversation"),
    projectId: row.projectId ? String(row.projectId) : null,
    model: row.model ? String(row.model) : null,
    customInstructions: row.customInstructions ? String(row.customInstructions) : null,
    pinned: Boolean(row.pinned),
    messageCount: Number(messageCount ?? row.messageCount ?? 0),
    createdAt: Number(row.createdAt),
    updatedAt: Number(row.updatedAt),
    lastMessageAt: Number(row.lastMessageAt ?? row.updatedAt),
  };
}

export function getChatHistory(userId: string, sessionKey: string, limit = 200): ChatMessage[] {
  return (db.listChatMessages(userId, sessionKey, limit) as any[]).map(messageFromRow);
}

export function appendChatMessage(input: {
  userId: string;
  sessionKey: string;
  role: "user" | "assistant";
  content: string;
  model: string | null;
  now: number;
  attachments?: ChatAttachment[];
}): ChatMessage {
  db.insertChatMessage({
    userId: input.userId,
    sessionKey: input.sessionKey,
    role: input.role,
    content: input.content,
    model: input.model,
    now: input.now,
    attachments: input.attachments?.length ? input.attachments : undefined,
  });
  const history = db.listChatMessages(input.userId, input.sessionKey, 200) as any[];
  const last = history[history.length - 1];
  if (!last) throw new Error("failed to persist chat message");
  return messageFromRow(last);
}

export function ensureConversation(input: {
  userId: string;
  conversationId: string;
  titleHint?: string;
  projectId?: string | null;
  model?: string | null;
  customInstructions?: string | null;
}): ConversationSummary {
  const existing = db.findConversation(input.userId, input.conversationId);
  if (existing) return summaryFromRow(existing);
  const history = getChatHistory(input.userId, input.conversationId, 1);
  const title = input.titleHint?.trim()
    || (history[0]?.content ? conversationTitleFromContent(history[0].content) : "New conversation");
  const now = Date.now();
  db.insertConversation({
    id: input.conversationId,
    userId: input.userId,
    title,
    projectId: input.projectId ?? null,
    model: input.model ?? null,
    customInstructions: input.customInstructions ?? null,
    now,
  });
  return summaryFromRow(db.findConversation(input.userId, input.conversationId));
}

export function createConversation(input: {
  userId: string;
  title?: string;
  projectId?: string | null;
  model?: string | null;
  customInstructions?: string | null;
}): ConversationSummary {
  const id = randomUUID();
  const now = Date.now();
  db.insertConversation({
    id,
    userId: input.userId,
    title: String(input.title || "New conversation").slice(0, 200),
    projectId: input.projectId ?? null,
    model: input.model ?? null,
    customInstructions: input.customInstructions ?? null,
    now,
  });
  return summaryFromRow(db.findConversation(input.userId, id));
}

export function listConversationSummaries(userId: string, query = ""): ConversationSummary[] {
  const normalized = query.trim();
  const rows = normalized ? db.searchConversations(userId, normalized, 100) : db.listConversations(userId, 200);
  const summaries = (rows as any[]).map((row) => summaryFromRow(row));
  const seen = new Set(summaries.map((item) => item.id));
  for (const legacy of db.listLegacyConversationKeys(userId) as any[]) {
    if (seen.has(String(legacy.id))) continue;
    if (normalized) {
      const title = String(legacy.firstUserContent || "Conversation");
      const messages = getChatHistory(userId, String(legacy.id), 200);
      const matches = title.toLowerCase().includes(normalized.toLowerCase())
        || messages.some((message) => message.content.toLowerCase().includes(normalized.toLowerCase()));
      if (!matches) continue;
    }
    summaries.push({
      id: String(legacy.id),
      title: conversationTitleFromContent(String(legacy.firstUserContent || "Conversation")),
      projectId: null,
      model: null,
      customInstructions: null,
      pinned: false,
      messageCount: Number(legacy.messageCount || 0),
      createdAt: Number(legacy.createdAt),
      updatedAt: Number(legacy.lastMessageAt),
      lastMessageAt: Number(legacy.lastMessageAt),
    });
  }
  return summaries.sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.lastMessageAt - a.lastMessageAt);
}

export function getConversationDetail(userId: string, conversationId: string): ConversationDetail | null {
  const row = db.findConversation(userId, conversationId);
  if (!row) {
    const messages = getChatHistory(userId, conversationId, 200);
    if (!messages.length) return null;
    const summary = ensureConversation({ userId, conversationId });
    return { ...summary, messageCount: messages.length, messages };
  }
  const messages = getChatHistory(userId, conversationId, 200);
  return { ...summaryFromRow(row), messageCount: messages.length, messages };
}

export function updateConversation(input: {
  userId: string;
  conversationId: string;
  title?: string;
  projectId?: string | null;
  model?: string | null;
  customInstructions?: string | null;
  pinned?: boolean;
}): ConversationSummary | null {
  if (input.model && !isAllowedChatModel(input.model)) return null;
  const updated = db.updateConversation({
    userId: input.userId,
    conversationId: input.conversationId,
    title: input.title?.trim().slice(0, 200),
    projectId: input.projectId,
    model: input.model,
    customInstructions: input.customInstructions?.slice(0, 8000),
    pinned: input.pinned,
    now: Date.now(),
  });
  return updated ? summaryFromRow(updated) : null;
}

export function deleteConversation(userId: string, conversationId: string): boolean {
  if (!db.findConversation(userId, conversationId)) {
    if (!getChatHistory(userId, conversationId, 1).length) return false;
  }
  db.deleteConversation(userId, conversationId);
  return true;
}

export function exportConversation(userId: string, conversationId: string, format: "markdown" | "json"): string {
  const detail = getConversationDetail(userId, conversationId);
  if (!detail) throw new Error("conversation_not_found");
  if (format === "json") return JSON.stringify(detail, null, 2);
  const lines = [`# ${detail.title}`, "", `Exported: ${new Date().toISOString()}`, ""];
  for (const message of detail.messages) {
    lines.push(`## ${message.role === "user" ? "You" : "Assistant"}${message.model ? ` · ${message.model}` : ""}`);
    lines.push("", message.content, "");
    if (message.attachments?.length) {
      lines.push(`Attachments: ${message.attachments.map((item) => item.name).join(", ")}`, "");
    }
  }
  return lines.join("\n");
}

export function buildMessagesForAi(input: {
  history: ChatMessage[];
  customInstructions?: string | null;
  search?: WebSearchContext;
  attachments?: ChatAttachment[];
}): { role: "system" | "user" | "assistant"; content: string }[] {
  return buildMessages(input);
}

function buildMessages(input: {
  history: ChatMessage[];
  customInstructions?: string | null;
  search?: WebSearchContext;
  attachments?: ChatAttachment[];
}): { role: "system" | "user" | "assistant"; content: string }[] {
  const messages: { role: "system" | "user" | "assistant"; content: string }[] = [];
  if (input.customInstructions?.trim()) {
    messages.push({
      role: "system",
      content: `Custom instructions from the user (follow them when they do not conflict with safety):\n${input.customInstructions.trim()}`,
    });
  }
  if (input.search?.results.length) {
    messages.push({
      role: "system",
      content: [
        "Realtime web search results are included below. Use them when relevant and cite source URLs in the answer.",
        `Search query: ${input.search.query}`,
        ...input.search.results.map((result, index) => [`[${index + 1}] ${result.title}`, result.url, result.snippet].join("\n")),
      ].join("\n\n"),
    });
  }
  if (input.attachments?.length) {
    const attachmentText = input.attachments.map((attachment) => {
      if (attachment.analysis) return `[Image: ${attachment.name}]\n${attachment.analysis}`;
      if (attachment.content) return `[File: ${attachment.name}]\n${attachment.content}`;
      return `[Attachment: ${attachment.name}]`;
    }).join("\n\n");
    messages.push({ role: "system", content: `The user attached the following material:\n\n${attachmentText}` });
  }
  for (const message of input.history) messages.push({ role: message.role, content: message.content });
  return messages;
}

async function runAssistantForHistory(input: {
  userId: string;
  conversationId: string;
  history: ChatMessage[];
  model?: string | null;
  customInstructions?: string | null;
  search?: WebSearchContext;
  attachments?: ChatAttachment[];
}): Promise<{ assistantMessage: ChatMessage; ai: Awaited<ReturnType<typeof runAiFallback>> }> {
  if (input.model && !isAllowedChatModel(input.model)) throw new Error("model_not_allowed");
  const ai = await runAiFallback({
    messages: buildMessages({
      history: input.history,
      customInstructions: input.customInstructions,
      search: input.search,
      attachments: input.attachments,
    }),
    preferredModel: input.model,
  });
  const assistantMessage = appendChatMessage({
    userId: input.userId,
    sessionKey: input.conversationId,
    role: "assistant",
    content: ai.content,
    model: ai.model,
    now: Date.now(),
  });
  db.touchConversation(input.userId, input.conversationId, Date.now(), ai.model);
  return { assistantMessage, ai };
}

export async function runAssistantTurn(input: {
  userId: string;
  sessionKey: string;
  content: string;
  search?: WebSearchContext;
  model?: string | null;
  customInstructions?: string | null;
  attachments?: ChatAttachment[];
  projectId?: string | null;
}): Promise<{ userMessage: ChatMessage; assistantMessage: ChatMessage; ai: Awaited<ReturnType<typeof runAiFallback>> }> {
  if (input.model && !isAllowedChatModel(input.model)) throw new Error("model_not_allowed");
  const now = Date.now();
  ensureConversation({
    userId: input.userId,
    conversationId: input.sessionKey,
    titleHint: input.content,
    projectId: input.projectId ?? null,
    model: input.model ?? null,
    customInstructions: input.customInstructions ?? null,
  });
  const userMessage = appendChatMessage({
    userId: input.userId,
    sessionKey: input.sessionKey,
    role: "user",
    content: input.content,
    model: null,
    now,
    attachments: input.attachments,
  });
  db.touchConversation(input.userId, input.sessionKey, now);
  const history = getChatHistory(input.userId, input.sessionKey, 200);
  const { assistantMessage, ai } = await runAssistantForHistory({
    userId: input.userId,
    conversationId: input.sessionKey,
    history,
    model: input.model,
    customInstructions: input.customInstructions,
    search: input.search,
    attachments: input.attachments,
  });
  return { userMessage, assistantMessage, ai };
}

export async function regenerateAssistant(input: {
  userId: string;
  conversationId: string;
  model?: string | null;
  customInstructions?: string | null;
  search?: WebSearchContext;
}): Promise<{ assistantMessage: ChatMessage; ai: Awaited<ReturnType<typeof runAiFallback>> }> {
  const history = getChatHistory(input.userId, input.conversationId, 200);
  if (!history.length) throw new Error("conversation_empty");
  const lastAssistant = [...history].reverse().find((message) => message.role === "assistant");
  if (lastAssistant) db.deleteChatMessage(input.userId, lastAssistant.id);
  const remaining = getChatHistory(input.userId, input.conversationId, 200);
  return runAssistantForHistory({
    userId: input.userId,
    conversationId: input.conversationId,
    history: remaining,
    model: input.model,
    customInstructions: input.customInstructions,
    search: input.search,
  });
}

export async function editUserMessage(input: {
  userId: string;
  conversationId: string;
  messageId: number;
  content: string;
  model?: string | null;
  customInstructions?: string | null;
  search?: WebSearchContext;
}): Promise<{ userMessage: ChatMessage; assistantMessage: ChatMessage; ai: Awaited<ReturnType<typeof runAiFallback>> }> {
  const existing = db.findChatMessage(input.userId, input.messageId);
  if (!existing || String(existing.sessionKey) !== input.conversationId || String(existing.role) !== "user") {
    throw new Error("message_not_found");
  }
  const userMessage = messageFromRow(db.updateChatMessage(input.userId, input.messageId, input.content, Date.now()));
  db.deleteChatMessagesAfter(input.userId, input.conversationId, input.messageId);
  const history = getChatHistory(input.userId, input.conversationId, 200);
  const { assistantMessage, ai } = await runAssistantForHistory({
    userId: input.userId,
    conversationId: input.conversationId,
    history,
    model: input.model,
    customInstructions: input.customInstructions,
    search: input.search,
  });
  return { userMessage, assistantMessage, ai };
}
