import test from "node:test";
import assert from "node:assert/strict";
import { HubLogic, TOOLS, ANIMATIONS } from "../src/hub.js";

function fakeStorage() {
  const m = new Map();
  return {
    async get(k) { const v = m.get(k); return v === undefined ? undefined : structuredClone(v); },
    async put(k, v) { m.set(k, structuredClone(v)); },
    async delete(k) { m.delete(k); },
    async list({ prefix }) { const o = new Map(); for (const [k, v] of m) if (k.startsWith(prefix)) o.set(k, structuredClone(v)); return o; },
  };
}
const call = (h, name, args, id = 1) => h.mcp({ jsonrpc: "2.0", id, method: "tools/call", params: { name, arguments: args } });
const text = (r) => JSON.parse(r.result.content[0].text);

test("initialize echoes a supported version and lists tools", async () => {
  const h = new HubLogic(fakeStorage());
  const r = await h.mcp({ jsonrpc: "2.0", id: 1, method: "initialize", params: { protocolVersion: "2025-03-26" } });
  assert.equal(r.result.protocolVersion, "2025-03-26");
  const t = await h.mcp({ jsonrpc: "2.0", id: 2, method: "tools/list" });
  assert.deepEqual(t.result.tools.map((x) => x.name), TOOLS.map((x) => x.name));
  for (const x of TOOLS) assert.equal(x.inputSchema.type, "object");
  assert.equal(await h.mcp({ jsonrpc: "2.0", method: "notifications/initialized" }), null);
});

test("full life of a video request", async () => {
  let now = 1_000_000;
  const h = new HubLogic(fakeStorage(), () => now);
  const made = text(await call(h, "request_video", { topic: "Gravity", model_query: "boy", animations: ["walk", "Wave"], seconds: 12 }));
  assert.equal(made.status, "pending");
  assert.equal((await h.status()).waiting, 1);
  const job = await h.poll("0.1.30");
  assert.equal(job.id, made.id);
  assert.equal(job.params.model_query, "boy");
  assert.equal(await h.poll("0.1.30"), null, "a request is handed out once");
  assert.equal((await h.status()).phone_online, true);
  let u = await h.update({ id: job.id, status: "running", step: "Downloaded", progress: 0.3, models: [{ name: "Boy", source: "Grab3D", id: "x", license: "CC0", downloaded: true, rigged: false }] });
  assert.equal(u.cancel, false);
  await h.update({ id: job.id, status: "done", result: { video: { where: "Movies/OptimusX/a.mp4" } } });
  const got = text(await call(h, "get_request", { id: job.id }));
  assert.equal(got.status, "done");
  assert.equal(got.progress, 1);
  assert.equal(got.result.video.where, "Movies/OptimusX/a.mp4");
  assert.equal(got.models[0].name, "Boy");
  const late = await h.update({ id: job.id, status: "failed", error: "x" });
  assert.equal(late.ignored, true);
  assert.equal(text(await call(h, "get_request", { id: job.id })).status, "done");
  now += 60000;
  assert.equal((await h.status()).phone_online, false);
});

test("bad requests are refused with a useful sentence", async () => {
  const h = new HubLogic(fakeStorage());
  for (const [args, re] of [
    [{ topic: "x" }, /model_query/],
    [{ topic: "x", model_query: "a", animations: ["Moonwalk"] }, /Unknown animation/],
    [{ topic: "x", model_query: "a", seconds: 99 }, /seconds/],
    [{ topic: "x", model_url: "http://a/b.glb" }, /https/],
  ]) {
    const r = await call(h, "request_video", args);
    assert.equal(r.result.isError, true);
    assert.match(r.result.content[0].text, re);
  }
  assert.equal((await h.mcp({ jsonrpc: "2.0", id: 3, method: "nope" })).error.code, -32601);
});

test("cancel: pending is cancelled at once, running is flagged for the phone", async () => {
  const h = new HubLogic(fakeStorage());
  const a = text(await call(h, "request_rig", { model_query: "dog" }));
  assert.equal(text(await call(h, "cancel_request", { id: a.id })).status, "cancelled");
  assert.equal(await h.poll("v"), null);
  const b = text(await call(h, "request_video", { topic: "t", model_query: "dog" }));
  const job = await h.poll("v");
  assert.equal(job.id, b.id);
  await call(h, "cancel_request", { id: b.id });
  assert.equal((await h.update({ id: b.id, status: "running", step: "x" })).cancel, true);
  await h.update({ id: b.id, status: "cancelled" });
  assert.equal(text(await call(h, "get_request", { id: b.id })).status, "cancelled");
});

test("a running request the phone stops answering is marked failed", async () => {
  let now = 5_000_000;
  const h = new HubLogic(fakeStorage(), () => now);
  const a = text(await call(h, "request_video", { topic: "t", model_query: "dog" }));
  await h.poll("v");
  now += 21 * 60 * 1000;
  const g = text(await call(h, "get_request", { id: a.id }));
  assert.equal(g.status, "failed");
  assert.match(g.error, /stopped answering/);
});

test("animation names in the tool schema match what the app can make", () => {
  const v = TOOLS.find((t) => t.name === "request_video");
  assert.deepEqual(v.inputSchema.properties.animations.items.enum, ANIMATIONS);
});

test("the AIs that used the link are listed with their last time", async () => {
  let now = 1_000_000;
  const h = new HubLogic(fakeStorage(), () => now);
  await h.mcp({ jsonrpc: "2.0", id: 1, method: "initialize", params: { protocolVersion: "2025-03-26", clientInfo: { name: "Claude", version: "1.0" } } });
  now += 5000;
  await h.mcp({ jsonrpc: "2.0", id: 2, method: "initialize", params: { protocolVersion: "2025-03-26", clientInfo: { name: "Claude", version: "1.0" } } });
  now += 5000;
  await h.mcp({ jsonrpc: "2.0", id: 3, method: "initialize", params: { clientInfo: { name: "Other AI" } } });
  const c = await h.clients();
  assert.equal(c.length, 2);
  assert.equal(c[0].name, "Other AI");
  assert.equal(c[1].connects, 2);
  assert.equal(c[1].first_seen, 1_000_000);
});

test("a request remembers which AI sent it and the phone gets the name", async () => {
  const h = new HubLogic(fakeStorage());
  await h.mcp({ jsonrpc: "2.0", id: 1, method: "initialize", params: { clientInfo: { name: "Claude" } } });
  await call(h, "request_rig", { model_query: "dog" });
  const job = await h.poll("v");
  assert.equal(job.ai, "Claude");
});

test("file pieces are collected and become ready only when complete", async () => {
  const h = new HubLogic(fakeStorage());
  const a = { file_id: "f1", name: "a.mp4", topic: "t", parts: 2 };
  let r = text(await call(h, "send_file", { ...a, part: 2, content: "QUJD" }));
  assert.equal(r.complete, false);
  assert.deepEqual(await h.filesReady(), []);
  r = text(await call(h, "send_file", { ...a, part: 1, content: "REVG" }));
  assert.equal(r.complete, true);
  assert.equal((await h.filesReady()).length, 1);
  assert.equal((await h.filePart("f1", 1)).content, "REVG");
  await h.fileDone("f1");
  assert.deepEqual(await h.filesReady(), []);
  const bad = await call(h, "send_file", { ...a, part: 1, content: "not base64!" });
  assert.equal(bad.result.isError, true);
  const bad2 = await call(h, "send_file", { ...a, name: "x.exe", part: 1, content: "QUJD" });
  assert.equal(bad2.result.isError, true);
});
