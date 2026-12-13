import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { mkdirSync, mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { webScaffold } from "../src/scaffold.ts";

test("web scaffold is dependency-free and its generated tests pass", () => {
  const scaffold = webScaffold({ appName: "Notes Web" });
  assert.equal(scaffold.appName, "Notes Web");
  assert.ok(scaffold.files["index.html"].includes("<title>Notes Web</title>"));
  assert.ok(scaffold.files["src/app.js"].includes("export function greeting"));
  assert.ok(scaffold.files["tests/app.test.mjs"].includes("Hello, Ada!"));
  assert.ok(scaffold.files[".github/workflows/web-test.yml"].includes("npm test"));
  assert.equal(scaffold.files["app/src/main/AndroidManifest.xml"], undefined);

  const root = mkdtempSync(join(tmpdir(), "co-web-scaffold-"));
  for (const [path, content] of Object.entries(scaffold.files)) {
    const target = join(root, path);
    mkdirSync(dirname(target), { recursive: true });
    writeFileSync(target, content);
  }
  const env = { ...process.env };
  delete env.NODE_TEST_CONTEXT;
  const result = spawnSync(process.execPath, ["--test"], { cwd: root, encoding: "utf8", env });
  assert.equal(result.status, 0, `${result.stdout}\n${result.stderr}`);
  assert.match(`${result.stdout}${result.stderr}`, /pass 2/);
});

test("web scaffold rejects unsafe app names", () => {
  assert.throws(() => webScaffold({ appName: "<script>alert(1)</script>" }), /invalid_app_name/);
});
