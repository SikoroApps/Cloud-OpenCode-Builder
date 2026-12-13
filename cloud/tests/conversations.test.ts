import { test } from "node:test";
import assert from "node:assert/strict";
import { spawn, type ChildProcess } from "node:child_process";
import { mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const cloudRoot = dirname(dirname(fileURLToPath(import.meta.url)));
const PORT = 18083;
const baseUrl = `http://127.0.0.1:${PORT}`;

function startServer(dbPath: string): ChildProcess {
  return spawn(process.execPath, ["src/index.ts"], {
    cwd: cloudRoot,
    env: {
      ...process.env,
      CLOUD_DB_PATH: dbPath,
      CLOUD_AI_STUB: "1",
      PORT: String(PORT),
      HOST: "127.0.0.1",
    },
    stdio: ["ignore", "pipe", "pipe"],
  });
}

async function waitForHealth(child: ChildProcess): Promise<void> {
  for (let attempt = 0; attempt < 200; attempt += 1) {
    if (child.exitCode !== null) throw new Error("server exited before becoming healthy");
    try {
      const response = await fetch(`${baseUrl}/health`);
      if (response.ok) return;
    } catch {
      // Server not listening yet.
    }
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  throw new Error("server did not become healthy");
}

async function stopServer(child: ChildProcess): Promise<void> {
  child.kill("SIGTERM");
  await new Promise<void>((resolve) => child.once("exit", () => resolve()));
}

function auth(token: string): Record<string, string> {
  return { Authorization: `Bearer ${token}`, "Content-Type": "application/json" };
}

test("conversations, streaming, search, rename, export, regenerate, edit and settings work", async () => {
  const dbPath = join(mkdtempSync(join(tmpdir(), "co-conv-")), "test.sqlite");
  const server = startServer(dbPath);
  await waitForHealth(server);
  try {
    let response = await fetch(`${baseUrl}/api/auth/register`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email: "conversations@example.com", password: "password-1234" }),
    });
    assert.equal(response.status, 201);
    const token = String(((await response.json()) as any).token);

    response = await fetch(`${baseUrl}/api/conversations`, {
      method: "POST",
      headers: auth(token),
      body: JSON.stringify({ title: "Calculator app" }),
    });
    assert.equal(response.status, 201);
    const conversation = ((await response.json()) as any).conversation;
    assert.equal(conversation.title, "Calculator app");
    const conversationId = String(conversation.id);

    response = await fetch(`${baseUrl}/api/chat/stream`, {
      method: "POST",
      headers: auth(token),
      body: JSON.stringify({ conversationId, content: "Build a simple calculator" }),
    });
    assert.equal(response.status, 200);
    assert.match(String(response.headers.get("content-type")), /text\/event-stream/);
    const stream = await response.text();
    assert.match(stream, /event: meta/);
    assert.match(stream, /event: delta/);
    assert.match(stream, /STUB:Build a simple calculator/);
    assert.match(stream, /event: done/);

    response = await fetch(`${baseUrl}/api/conversations`, { headers: auth(token) });
    assert.equal(response.status, 200);
    const list = ((await response.json()) as any).conversations as any[];
    assert.equal(list.length, 1);
    assert.equal(list[0].messageCount, 2);

    response = await fetch(`${baseUrl}/api/conversations?q=calculator`, { headers: auth(token) });
    assert.equal(response.status, 200);
    assert.equal(((await response.json()) as any).conversations.length, 1);

    response = await fetch(`${baseUrl}/api/conversations/${conversationId}`, {
      method: "PATCH",
      headers: auth(token),
      body: JSON.stringify({ title: "Renamed calculator", pinned: true }),
    });
    assert.equal(response.status, 200);
    assert.equal(((await response.json()) as any).conversation.title, "Renamed calculator");

    response = await fetch(`${baseUrl}/api/conversations/${conversationId}/export?format=markdown`, {
      headers: auth(token),
    });
    assert.equal(response.status, 200);
    const markdown = await response.text();
    assert.match(markdown, /# Renamed calculator/);
    assert.match(markdown, /Build a simple calculator/);

    response = await fetch(`${baseUrl}/api/chat/regenerate`, {
      method: "POST",
      headers: auth(token),
      body: JSON.stringify({ conversationId }),
    });
    assert.equal(response.status, 200);
    const regenerated = (await response.json()) as any;
    assert.equal(regenerated.assistantMessage.content, "STUB:Build a simple calculator");
    assert.equal(regenerated.conversation.messages.length, 2);

    const userMessage = regenerated.conversation.messages.find((message: any) => message.role === "user");
    response = await fetch(`${baseUrl}/api/chat/messages/${userMessage.id}/edit`, {
      method: "POST",
      headers: auth(token),
      body: JSON.stringify({ conversationId, content: "Build a calculator with history" }),
    });
    assert.equal(response.status, 200);
    const edited = (await response.json()) as any;
    assert.equal(edited.assistantMessage.content, "STUB:Build a calculator with history");
    assert.equal(edited.conversation.messages.length, 2);

    response = await fetch(`${baseUrl}/api/settings`, {
      method: "PUT",
      headers: auth(token),
      body: JSON.stringify({
        defaultModel: "openrouter/google/gemma-4-26b-a4b-it:free",
        customInstructions: "Answer as a concise Android engineer.",
        theme: "dark",
        webSearch: true,
      }),
    });
    assert.equal(response.status, 200);
    const settings = ((await response.json()) as any).settings;
    assert.equal(settings.theme, "dark");
    assert.equal(settings.webSearch, true);
    assert.match(settings.customInstructions, /Android engineer/);

    response = await fetch(`${baseUrl}/api/settings`, {
      method: "PUT",
      headers: auth(token),
      body: JSON.stringify({ defaultModel: "openrouter/paid-model" }),
    });
    assert.equal(response.status, 400);
    assert.equal(((await response.json()) as any).error, "model_not_allowed");

    response = await fetch(`${baseUrl}/api/auth/register`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email: "second@example.com", password: "password-1234" }),
    });
    assert.equal(response.status, 201);
    const secondToken = String(((await response.json()) as any).token);

    response = await fetch(`${baseUrl}/api/chat/stream`, {
      method: "POST",
      headers: auth(secondToken),
      body: JSON.stringify({ conversationId: "shared", content: "Second user's private message" }),
    });
    assert.equal(response.status, 200);
    await response.text();

    response = await fetch(`${baseUrl}/api/chat/stream`, {
      method: "POST",
      headers: auth(token),
      body: JSON.stringify({ conversationId: "shared", content: "First user's private message" }),
    });
    assert.equal(response.status, 200);
    await response.text();

    response = await fetch(`${baseUrl}/api/conversations/shared`, { headers: auth(secondToken) });
    assert.equal(response.status, 200);
    const secondDetail = ((await response.json()) as any).conversation;
    assert.match(secondDetail.messages[0].content, /Second user's private message/);

    response = await fetch(`${baseUrl}/api/conversations/shared`, { headers: auth(token) });
    assert.equal(response.status, 200);
    const firstDetail = ((await response.json()) as any).conversation;
    assert.match(firstDetail.messages[0].content, /First user's private message/);

    response = await fetch(`${baseUrl}/api/conversations/${conversationId}`, {
      method: "DELETE",
      headers: auth(token),
    });
    assert.equal(response.status, 204);
    response = await fetch(`${baseUrl}/api/conversations`, { headers: auth(token) });
    const remaining = ((await response.json()) as any).conversations as any[];
    assert.equal(remaining.some((item) => item.id === conversationId), false);
  } finally {
    await stopServer(server);
  }
});
