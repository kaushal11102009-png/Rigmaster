// Optimus X relay: the logic only (no Cloudflare imports), so it can be tested with plain Node.
// Claude -> MCP tools -> a queue of requests -> the phone app polls, works, and reports back.

export const ANIMATIONS = ["Idle", "Walk", "Run", "Wave", "Cheer", "Jump", "Backflip"];
const STALE_MS = 20 * 60 * 1000; // a running request with no news for this long is marked failed
const KEEP = 200;
const SERVER_VERSIONS = ["2025-06-18", "2025-03-26", "2024-11-05"];

const MODEL_PROPS = {
  model_query: { type: "string", description: "Words to search for in the model libraries, e.g. 'cartoon boy'. Use this OR model_id OR model_url." },
  model_id: { type: "string", description: "Exact model id from a library, if known." },
  model_url: { type: "string", description: "Direct https link to a .glb file." },
  model_source: { type: "string", enum: ["any", "grab3d", "mint", "toxsam", "mine"], description: "Which library to search. Default any. Grab3D has the characters; mint and toxsam have mostly props and vehicles. mine = the owner's own uploaded models (their video character): model_query matches its name, or the newest upload is used." },
  model_type: { type: "string", enum: ["human", "animal", "robot"], description: "Rig type. Only human rigs get body animations. Default human." },
};

export const TOOLS = [
  {
    name: "request_video",
    description:
      "Ask the Optimus X phone app to make a 3D animation video. The app finds a model, downloads it, rigs it, checks the rig, then records an MP4 on the phone. " +
      "It is asynchronous and the phone app must be open: call get_request with the returned id until status is done or failed. The video stays on the phone (Movies/OptimusX); you only get its description.",
    inputSchema: {
      type: "object",
      properties: {
        topic: { type: "string", description: "What the video is about (shown in the app's History)." },
        ...MODEL_PROPS,
        prop_query: { type: "string", description: "Optional object the character holds in its right hand, searched in the libraries, e.g. 'mango'. Not for face close-ups." },
        animations: { type: "array", items: { type: "string", enum: ANIMATIONS }, description: "Body animations played one after another, sharing the length equally. Default [Idle]." },
        face_animation: { type: "string", description: "Optional face expression clip name, if the rig has face bones." },
        seconds: { type: "integer", minimum: 3, maximum: 60, description: "Video length. Default 10." },
        orientation: { type: "string", enum: ["vertical", "wide"], description: "vertical = 9:16, wide = 16:9. Default vertical." },
        resolution: { type: "string", enum: ["720p", "1080p"], description: "Default 720p." },
        background: { type: "string", description: "white, green (chroma key), black, or a colour like #1A2B3C. Default white." },
        view: { type: "string", enum: ["full", "face"], description: "full body or face close-up. Default full." },
        camera: { type: "string", enum: ["fixed", "turntable"], description: "turntable slowly turns the model. Default fixed." },
        save_rigged_glb: { type: "boolean", description: "Also save the rigged GLB in Download/OptimusX." },
      },
      required: ["topic"],
    },
  },
  {
    name: "request_rig",
    description: "Ask the phone app to download a model and rig it (human rigs get face and body animations in the file), then save the rigged GLB in Download/OptimusX. Asynchronous: poll get_request.",
    inputSchema: { type: "object", properties: { topic: { type: "string", description: "Why this model is needed (shown in History)." }, ...MODEL_PROPS }, required: [] },
  },
  {
    name: "get_request",
    description: "Status of one request: status (pending, running, done, failed, cancelled), progress 0-1, the steps so far, the models used, the result or the error.",
    inputSchema: { type: "object", properties: { id: { type: "string" } }, required: ["id"] },
  },
  {
    name: "list_requests",
    description: "The most recent requests, newest first.",
    inputSchema: { type: "object", properties: { limit: { type: "integer", minimum: 1, maximum: 50 } } },
  },
  {
    name: "cancel_request",
    description: "Cancel a pending request, or ask the phone to stop a running one.",
    inputSchema: { type: "object", properties: { id: { type: "string" } }, required: ["id"] },
  },
  {
    name: "app_status",
    description: "Whether the phone app is online (it polls every few seconds while open), its version, and how many requests wait.",
    inputSchema: { type: "object", properties: {} },
  },
];

const clip = (s, n) => (typeof s === "string" ? s.slice(0, n) : s);

function publicJob(j, full) {
  const o = {
    id: j.id, kind: j.kind, topic: j.topic, status: j.status, progress: j.progress,
    created_at: new Date(j.createdAt).toISOString(), updated_at: new Date(j.updatedAt).toISOString(),
  };
  if (j.error) o.error = j.error;
  if (full) {
    o.params = j.params;
    o.steps = j.steps;
    o.models = j.models;
    if (j.result) o.result = j.result;
  } else if (j.result) {
    o.result = { video: j.result.video, model: j.result.model };
  }
  return o;
}

export class HubLogic {
  constructor(storage, now = () => Date.now()) {
    this.s = storage; // get/put/delete/list like Durable Object storage
    this.now = now;
  }

  async #jobs() {
    const m = await this.s.list({ prefix: "job:" });
    return [...m.values()].sort((a, b) => b.createdAt - a.createdAt);
  }

  async #expire(j) {
    if ((j.status === "running") && this.now() - j.updatedAt > STALE_MS) {
      j.status = "failed";
      j.error = "The phone app stopped answering while working on this.";
      j.updatedAt = this.now();
      await this.s.put("job:" + j.id, j);
    }
    return j;
  }

  async #get(id) {
    const j = await this.s.get("job:" + id);
    return j ? this.#expire(j) : null;
  }

  async create(kind, args) {
    const params = {};
    for (const k of Object.keys(args || {})) if (k !== "topic") params[k] = typeof args[k] === "string" ? clip(args[k], 400) : args[k];
    if (!params.model_query && !params.model_id && !params.model_url) throw new Error("Give model_query, model_id or model_url.");
    if (params.model_url && !/^https:\/\//.test(params.model_url)) throw new Error("model_url must be https.");
    if (params.animations !== undefined) {
      if (!Array.isArray(params.animations)) throw new Error("animations must be a list.");
      for (const a of params.animations) if (!ANIMATIONS.some((n) => n.toLowerCase() === String(a).toLowerCase())) throw new Error(`Unknown animation '${a}'. Available: ${ANIMATIONS.join(", ")}.`);
    }
    if (params.seconds !== undefined && !(Number.isInteger(params.seconds) && params.seconds >= 3 && params.seconds <= 60)) throw new Error("seconds must be an integer from 3 to 60.");
    const all = await this.#jobs();
    if (all.filter((j) => j.status === "pending").length >= 20) throw new Error("Too many waiting requests. Cancel some first.");
    const t = this.now();
    const id = "r" + t.toString(36) + Math.floor(Math.random() * 1296).toString(36).padStart(2, "0");
    const job = {
      id, kind, topic: clip(args.topic || params.model_query || "request", 200), params, ai: (await this.s.get("lastClient")) || "Claude", status: "pending", progress: 0,
      steps: [], models: [], result: null, error: null, cancelRequested: false, createdAt: t, updatedAt: t,
    };
    await this.s.put("job:" + id, job);
    for (const old of all.slice(KEEP - 1)) await this.s.delete("job:" + old.id);
    return job;
  }

  async cancel(id) {
    const j = await this.#get(id);
    if (!j) throw new Error("No such request.");
    if (j.status === "pending") { j.status = "cancelled"; j.updatedAt = this.now(); }
    else if (j.status === "running") { j.cancelRequested = true; j.updatedAt = this.now(); }
    else throw new Error(`Already ${j.status}.`);
    await this.s.put("job:" + id, j);
    return j;
  }

  // ---- phone side ----
  async seen(version) {
    await this.s.put("app", { lastSeen: this.now(), version: clip(String(version || "?"), 40) });
  }

  async poll(version) {
    await this.seen(version);
    const jobs = (await this.#jobs()).reverse(); // oldest first
    for (const j of jobs) await this.#expire(j);
    const next = jobs.find((j) => j.status === "pending");
    if (!next) return null;
    next.status = "running";
    next.updatedAt = this.now();
    next.steps.push({ t: this.now(), text: "Picked up by the phone" });
    await this.s.put("job:" + next.id, next);
    return { id: next.id, kind: next.kind, topic: next.topic, params: next.params, ai: next.ai || "Claude" };
  }

  async update(p) {
    const j = await this.#get(String(p.id || ""));
    if (!j) throw new Error("No such request.");
    if (["done", "failed", "cancelled"].includes(j.status)) return { ok: true, cancel: false, ignored: true };
    if (["running", "done", "failed", "cancelled"].includes(p.status)) j.status = p.status;
    if (typeof p.progress === "number" && p.progress >= 0 && p.progress <= 1) j.progress = p.progress;
    if (typeof p.step === "string" && p.step) { j.steps.push({ t: this.now(), text: clip(p.step, 300) }); j.steps = j.steps.slice(-60); }
    if (Array.isArray(p.models)) j.models = p.models.slice(0, 10).map((m) => ({ name: clip(m.name, 120), source: clip(m.source, 40), id: clip(m.id, 80), license: clip(m.license, 80), downloaded: !!m.downloaded, rigged: !!m.rigged, note: clip(m.note || "", 200) }));
    if (p.result && typeof p.result === "object") j.result = p.result;
    if (typeof p.error === "string") j.error = clip(p.error, 600);
    if (j.status === "done") j.progress = 1;
    j.updatedAt = this.now();
    await this.s.put("job:" + j.id, j);
    return { ok: true, cancel: j.cancelRequested === true };
  }

  // ---- which AIs used the link ----
  async client(info) {
    const name = clip(String((info && info.name) || "Unknown AI"), 60);
    const key = "client:" + name.toLowerCase();
    const old = (await this.s.get(key)) || { name, firstSeen: this.now(), count: 0 };
    old.version = clip(String((info && info.version) || ""), 30);
    old.lastSeen = this.now();
    old.count += 1;
    await this.s.put(key, old);
    await this.s.put("lastClient", name);
  }

  async clients() {
    const m = await this.s.list({ prefix: "client:" });
    return [...m.values()].sort((a, b) => b.lastSeen - a.lastSeen).slice(0, 20)
      .map((c) => ({ name: c.name, version: c.version, first_seen: c.firstSeen, last_seen: c.lastSeen, connects: c.count }));
  }

  async status() {
    const a = (await this.s.get("app")) || null;
    const jobs = await this.#jobs();
    const online = !!a && this.now() - a.lastSeen < 30000;
    return {
      phone_online: online,
      last_seen: a ? new Date(a.lastSeen).toISOString() : null,
      app_version: a ? a.version : null,
      waiting: jobs.filter((j) => j.status === "pending").length,
      running: jobs.filter((j) => j.status === "running").length,
      note: online ? "The phone app is online." : "The phone app is not online. Requests wait until the person opens Optimus X.",
    };
  }

  // ---- MCP (JSON-RPC 2.0) ----
  async mcp(msg) {
    const id = msg.id;
    const ok = (result) => ({ jsonrpc: "2.0", id, result });
    const err = (code, message) => ({ jsonrpc: "2.0", id, error: { code, message } });
    if (msg.id === undefined) return null; // notification
    switch (msg.method) {
      case "initialize": {
        const want = msg.params && msg.params.protocolVersion;
        await this.client(msg.params && msg.params.clientInfo);
        return ok({
          protocolVersion: SERVER_VERSIONS.includes(want) ? want : SERVER_VERSIONS[0],
          capabilities: { tools: { listChanged: false } },
          serverInfo: { name: "rigmaster-relay", version: "1.0.0" },
          instructions: "Optimus X makes rigged 3D character videos on the owner's phone. Use request_video, then poll get_request. The phone app must be open.",
        });
      }
      case "ping": return ok({});
      case "tools/list": return ok({ tools: TOOLS });
      case "tools/call": {
        const name = msg.params && msg.params.name;
        const a = (msg.params && msg.params.arguments) || {};
        try {
          let out;
          if (name === "request_video" || name === "request_rig") {
            const j = await this.create(name === "request_video" ? "video" : "rig", a);
            out = { id: j.id, status: j.status, next: "Call get_request with this id until status is done or failed. The phone app must be open." };
          } else if (name === "get_request") {
            const j = await this.#get(String(a.id || ""));
            if (!j) throw new Error("No such request.");
            out = publicJob(j, true);
          } else if (name === "list_requests") {
            const n = Math.min(Math.max(parseInt(a.limit || 10, 10) || 10, 1), 50);
            const jobs = (await this.#jobs()).slice(0, n);
            for (const j of jobs) await this.#expire(j);
            out = { requests: jobs.map((j) => publicJob(j, false)) };
          } else if (name === "cancel_request") {
            const j = await this.cancel(String(a.id || ""));
            out = { id: j.id, status: j.status, note: j.cancelRequested ? "Stop requested; the phone will stop at its next step." : undefined };
          } else if (name === "app_status") {
            out = await this.status();
          } else {
            return err(-32602, `Unknown tool ${name}`);
          }
          return ok({ content: [{ type: "text", text: JSON.stringify(out, null, 2) }] });
        } catch (e) {
          return ok({ isError: true, content: [{ type: "text", text: String(e.message || e) }] });
        }
      }
      default: return err(-32601, `Method not found: ${msg.method}`);
    }
  }
}
