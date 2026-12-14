import test from "node:test";
import assert from "node:assert/strict";
import { api } from "../src/api.js";

test("API sends the bearer token without a caller-controlled identity header", async () => {
  const original = global.fetch;
  global.fetch = async (url, options) => {
    assert.equal(url, "/api/test");
    assert.equal(options.headers.Authorization, "Bearer secret");
    assert.equal(options.headers["X-User-Id"], undefined);
    assert.equal(options.body, '{"value":"é"}');
    return new Response('{"ok":true}', { status: 200 });
  };
  try { assert.deepEqual(await api("/api/test", { method: "POST", body: { value: "é" } }, { token: "secret", userId: "spoof" }), { ok: true }); }
  finally { global.fetch = original; }
});
test("server rejection preserves status and the user-facing reason", async () => {
  const original = global.fetch;
  global.fetch = async () => new Response('{"message":"Session expirée"}', { status: 401 });
  try { await assert.rejects(api("/api/test"), error => error.status === 401 && error.message === "Session expirée"); }
  finally { global.fetch = original; }
});
test("caller cancellation stays distinguishable from connectivity failures", async () => {
  const original = global.fetch;
  global.fetch = async () => { throw new DOMException("Aborted", "AbortError"); };
  const controller = new AbortController(); controller.abort();
  try { await assert.rejects(api("/api/test", { signal: controller.signal }), error => error.name === "AbortError"); }
  finally { global.fetch = original; }
});
