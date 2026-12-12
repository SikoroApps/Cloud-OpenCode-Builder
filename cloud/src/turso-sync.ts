import { MessageChannel, receiveMessageOnPort, Worker, type MessagePort } from "node:worker_threads";

export interface SyncStatement {
  run(...params: unknown[]): { changes: number; lastInsertRowid?: number | bigint };
  get(...params: unknown[]): any;
  all(...params: unknown[]): any[];
}

export interface SyncDatabase {
  prepare(sql: string): SyncStatement;
  exec(sql: string): void;
  close(): void;
}

type Mode = "run" | "get" | "all" | "exec";

interface Request {
  id: number;
  mode: Mode;
  sql: string;
  params: unknown[];
}

interface Response {
  id: number;
  ok: boolean;
  value?: unknown;
  error?: string;
}

let worker: Worker | null = null;
let port: MessagePort | null = null;
let fatal: string | null = null;
let nextId = 1;
const signal = new Int32Array(new SharedArrayBuffer(4));
const timeoutMs = Math.max(1_000, Number(process.env.TURSO_QUERY_TIMEOUT_MS || 30_000));

function notify(): void {
  Atomics.store(signal, 0, 1);
  Atomics.notify(signal, 0);
}

function start(): void {
  if (worker) return;
  const { port1, port2 } = new MessageChannel();
  port = port1;
  worker = new Worker(new URL("./turso-sync-worker.mjs", import.meta.url), {
    workerData: {
      port: port2,
      signal,
      url: (process.env.TURSO_DATABASE_URL || "").trim(),
      authToken: (process.env.TURSO_AUTH_TOKEN || "").trim() || undefined,
    },
    transferList: [port2],
  });
  worker.on("error", (error) => {
    fatal = `turso_worker_error: ${String(error?.message || error).slice(0, 300)}`;
    notify();
  });
  worker.on("exit", (code) => {
    if (worker && code !== 0) {
      fatal = `turso_worker_exit_${code}`;
      notify();
    }
  });
  worker.unref();
}

function call(mode: Mode, sql: string, params: unknown[]): unknown {
  start();
  if (fatal) throw new Error(fatal);
  const id = nextId++;
  port!.postMessage({ id, mode, sql, params } satisfies Request);
  const deadline = Date.now() + timeoutMs;
  for (;;) {
    const received = receiveMessageOnPort(port!);
    if (received) {
      const response = received.message as Response;
      if (response.id !== id) continue;
      if (!response.ok) throw new Error(response.error || "turso_query_failed");
      return response.value;
    }
    const remaining = deadline - Date.now();
    if (remaining <= 0) throw new Error("turso_query_timeout");
    Atomics.wait(signal, 0, 0, Math.min(remaining, 100));
    if (Atomics.load(signal, 0) === 1) Atomics.store(signal, 0, 0);
    if (fatal) throw new Error(fatal);
  }
}

/**
 * Synchronous facade over Turso's fetch-only driver. The driver is async, so a
 * dedicated worker thread owns it while the main thread blocks per query. This
 * keeps the existing synchronous database code unchanged for free-tier deploys.
 */
export function createTursoDatabase(): SyncDatabase {
  return {
    prepare(sql: string): SyncStatement {
      return {
        run(...params: unknown[]) {
          return call("run", sql, params) as { changes: number; lastInsertRowid?: number | bigint };
        },
        get(...params: unknown[]) {
          return call("get", sql, params);
        },
        all(...params: unknown[]) {
          return call("all", sql, params) as any[];
        },
      };
    },
    exec(sql: string): void {
      call("exec", sql, []);
    },
    close(): void {
      if (worker) {
        const current = worker;
        worker = null;
        port = null;
        void current.terminate();
      }
    },
  };
}
