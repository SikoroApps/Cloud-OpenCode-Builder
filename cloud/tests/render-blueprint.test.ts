import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const renderYaml = readFileSync(new URL("../../render.yaml", import.meta.url), "utf8");

test("render blueprint uses the free profile with a durable Turso database", () => {
  assert.match(renderYaml, /runtime: docker/);
  assert.match(renderYaml, /rootDir: cloud/);
  assert.match(renderYaml, /healthCheckPath: \/health/);
  assert.match(renderYaml, /plan: free/);
  assert.match(renderYaml, /TURSO_DATABASE_URL/);
  assert.match(renderYaml, /TURSO_AUTH_TOKEN/);
  assert.match(renderYaml, /CLOUD_REQUIRE_DURABLE_DB/);
  assert.doesNotMatch(renderYaml, /plan: starter/);
  assert.doesNotMatch(renderYaml, /disk:/);
  assert.doesNotMatch(renderYaml, /CLOUD_DB_PATH/);
});

test("render blueprint leaves coding jobs to the GitHub Actions worker", () => {
  assert.match(renderYaml, /CLOUD_WORKER_ENABLED\n\s+value: "0"/);
  assert.match(renderYaml, /CLOUD_WORKER_REPO/);
  assert.match(renderYaml, /CODING_ENGINE/);
  assert.match(renderYaml, /CLOUD_WORKER_DISPATCH_TOKEN/);
});

test("render blueprint does not contain credential values", () => {
  const lines = renderYaml.split("\n");
  const secretName = /(KEY|SECRET|TOKEN|CLIENT_ID)$/;
  let checked = 0;
  for (let index = 0; index < lines.length; index += 1) {
    const match = lines[index].match(/^\s*-\s*key:\s*(\S+)\s*$/);
    if (!match || !secretName.test(match[1])) continue;
    checked += 1;
    assert.match(lines[index + 1] ?? "", /sync:\s*false/, `secret ${match[1]} must be unset`);
  }
  assert.ok(checked >= 4, `expected several unset secret names, saw ${checked}`);
});
