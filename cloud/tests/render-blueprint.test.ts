import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const renderYaml = readFileSync(new URL("../../render.yaml", import.meta.url), "utf8");

test("render blueprint deploys the backend image with a health check", () => {
  assert.match(renderYaml, /runtime: docker/);
  assert.match(renderYaml, /rootDir: cloud/);
  assert.match(renderYaml, /healthCheckPath: \/health/);
  assert.match(renderYaml, /CLOUD_DB_PATH/);
  assert.match(renderYaml, /\/data/);
});

test("render blueprint keeps persistent storage and the worker enabled", () => {
  assert.match(renderYaml, /disk:/);
  assert.match(renderYaml, /mountPath: \/data/);
  assert.match(renderYaml, /CLOUD_WORKER_ENABLED/);
  assert.match(renderYaml, /CODING_ENGINE/);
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
