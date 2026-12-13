import { test } from "node:test";
import assert from "node:assert/strict";
import { Buffer } from "node:buffer";
import { createStoredZip, findZipFileByExtension } from "../src/zip.ts";
import { makeStoredZip } from "./test-zip.ts";

test("APK is read from an artifact ZIP without extracting other files", () => {
  const zip = makeStoredZip([
    { name: "README.txt", content: "not an apk" },
    { name: "app/build/outputs/apk/debug/app-debug.apk", content: "APK-BYTES" },
  ]);
  const entry = findZipFileByExtension(zip, ".apk");
  assert.equal(entry?.filename, "app/build/outputs/apk/debug/app-debug.apk");
  assert.equal(Buffer.from(entry!.content).toString("utf8"), "APK-BYTES");
  assert.equal(findZipFileByExtension(zip, ".jks"), null);
});

test("invalid ZIP data is rejected safely", () => {
  assert.equal(findZipFileByExtension(new Uint8Array([1, 2, 3]), ".apk"), null);
});

test("project archive ZIP has valid headers, UTF-8 names and central directory", () => {
  const zip = createStoredZip([
    { filename: "index.html", content: Buffer.from("<h1>Hello</h1>") },
    { filename: "src/app.js", content: Buffer.from("export const answer = 42;") },
  ], new Date("2026-01-02T03:04:06Z"));
  assert.equal(zip.readUInt32LE(0), 0x04034b50);
  assert.equal(zip.readUInt16LE(6) & 0x0800, 0x0800);
  const html = findZipFileByExtension(zip, ".html");
  assert.equal(html?.filename, "index.html");
  assert.equal(Buffer.from(html!.content).toString("utf8"), "<h1>Hello</h1>");
  const js = findZipFileByExtension(zip, ".js");
  assert.equal(js?.filename, "src/app.js");
  assert.equal(zip.readUInt32LE(zip.length - 22), 0x06054b50);
  assert.equal(zip.readUInt16LE(zip.length - 22 + 10), 2);
});

test("project archive rejects path traversal entries", () => {
  assert.throws(
    () => createStoredZip([{ filename: "../outside.txt", content: Buffer.from("x") }]),
    /zip_path_traversal/,
  );
});
