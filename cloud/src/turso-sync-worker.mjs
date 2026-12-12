import { workerData } from "node:worker_threads";
import { connect } from "@tursodatabase/serverless";

const { port, signal, url, authToken } = workerData;
const shared = new Int32Array(signal);
const db = connect({
  url,
  authToken: authToken || undefined,
  defaultQueryTimeout: Math.max(5_000, Number(process.env.TURSO_QUERY_TIMEOUT_MS || 20_000)),
});

function splitStatements(sql) {
  return sql
    .split(";")
    .map((statement) => statement.trim())
    .filter(Boolean);
}

port.on("message", async (request) => {
  try {
    let value;
    if (request.mode === "run") {
      value = await db.run(request.sql, ...request.params);
    } else if (request.mode === "get") {
      value = (await db.get(request.sql, ...request.params)) ?? undefined;
    } else if (request.mode === "all") {
      value = await db.all(request.sql, ...request.params);
    } else if (request.mode === "exec") {
      for (const statement of splitStatements(request.sql)) await db.run(statement);
    } else {
      throw new Error("turso_unknown_mode");
    }
    port.postMessage({ id: request.id, ok: true, value });
  } catch (error) {
    port.postMessage({ id: request.id, ok: false, error: String(error?.message || error).slice(0, 500) });
  } finally {
    Atomics.store(shared, 0, 1);
    Atomics.notify(shared, 0);
  }
});
