import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const workflowPath = new URL("../../.github/workflows/android-release.yml", import.meta.url);
const workflow = readFileSync(workflowPath, "utf8");

test("signed release workflow is dispatch/tag triggered and secret-gated", () => {
  assert.match(workflow, /workflow_dispatch:/);
  assert.match(workflow, /push:\n\s+tags:\n\s+- 'v\*'/);
  assert.match(workflow, /permissions:\n\s+contents: write/);
  for (const secret of [
    "ANDROID_KEYSTORE_BASE64",
    "ANDROID_KEYSTORE_PASSWORD",
    "ANDROID_KEY_ALIAS",
    "ANDROID_KEY_PASSWORD",
  ]) {
    assert.match(workflow, new RegExp(`secrets\\.${secret}`));
  }
});

test("signed release workflow publishes the verified APK to GitHub Releases", () => {
  assert.match(workflow, /gh release create/);
  assert.match(workflow, /gh release upload/);
  assert.match(workflow, /apk-release-evidence\.txt/);
  assert.match(workflow, /RELEASE_TAG/);
});

test("signed release workflow verifies and uploads the APK", () => {
  assert.match(workflow, /assembleRelease/);
  assert.match(workflow, /apksigner/);
  assert.match(workflow, /verify --verbose --print-certs/);
  assert.match(workflow, /sha256sum "\$APK"/);
  assert.match(workflow, /com\.sikorokoro44\.cloudopencode/);
  assert.match(workflow, /name: app-release-signed/);
  assert.match(workflow, /name: app-release-signed-evidence/);
});

test("signed release workflow requires an https backend url", () => {
  assert.match(workflow, /CLOUD_BASE_URL/);
  assert.match(workflow, /must use https/);
  assert.match(workflow, /vars\.CLOUD_BASE_URL/);
});

test("Android CI verifies resolved buildscript dependency versions", () => {
  const ci = readFileSync(new URL("../../.github/workflows/android-ci.yml", import.meta.url), "utf8");
  const build = readFileSync(new URL("../../android/build.gradle.kts", import.meta.url), "utf8");
  assert.match(ci, /verifyForcedDependencies/);
  assert.match(build, /tasks\.register\("verifyForcedDependencies"\)/);
  assert.match(build, /4\.1\.137\.Final/);
  assert.match(build, /33\.7\.2-jre/);
  assert.match(build, /3\.18\.0/);
});

test("signing smoke workflow is test-only and never publishes a release", () => {
  const smoke = readFileSync(new URL("../../.github/workflows/android-signing-smoke.yml", import.meta.url), "utf8");
  assert.match(smoke, /workflow_dispatch:/);
  assert.match(smoke, /push:\n\s+tags:\n\s+- 'signing-smoke-\*'/);
  assert.doesNotMatch(smoke, /branches:/);
  assert.match(smoke, /install-smoke:/);
  assert.match(smoke, /download-artifact@v7/);
  assert.match(smoke, /adb install -r/);
  assert.match(smoke, /com\.sikorokoro44\.cloudopencode\/\.MainActivity/);
  assert.doesNotMatch(smoke, /gh release/);
  assert.doesNotMatch(smoke, /\$\{\{\s*secrets\./);
  assert.match(smoke, /TEST-ONLY/);
  assert.match(smoke, /keytool -genkeypair/);
  assert.match(smoke, /assembleRelease/);
  assert.match(smoke, /apksigner/);
  assert.match(smoke, /name: app-release-test-signed/);
});
