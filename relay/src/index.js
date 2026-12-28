import { HubLogic } from "./hub.js";

const JSON_HEADERS = { "content-type": "application/json", "cache-control": "no-store" };
const json = (obj, status = 200) => new Response(JSON.stringify(obj), { status, headers: JSON_HEADERS });

function same(a, b) {
  if (a.length !== b.length) return false;
  let d = 0;
  for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const parts = url.pathname.split("/").filter(Boolean);
    // Public sign-in details of the Optimus X app (OAuth "client ID metadata document"). No secrets in it.
    if (parts.length === 2 && parts[0] === "oauth" && parts[1] === "client.json") {
      return new Response(JSON.stringify({
        client_id: `${url.origin}/oauth/client.json`,
        client_name: "Optimus X",
        redirect_uris: ["optimusx://oauth"],
        grant_types: ["authorization_code", "refresh_token"],
        response_types: ["code"],
        token_endpoint_auth_method: "none",
      }), { headers: { "content-type": "application/json", "cache-control": "public, max-age=300" } });
    }
    if (parts.length === 0) return new Response("Optimus X relay is running.", { headers: { "content-type": "text/plain" } });
    const token = env.TOKEN;
    if (typeof token !== "string" || token.length < 24) return json({ error: "The TOKEN secret is not set (at least 24 characters)." }, 500);
    if (parts.length < 2 || !same(parts[1], token)) return json({ error: "Not found" }, 404);
    if (parts[0] !== "mcp" && parts[0] !== "app") return json({ error: "Not found" }, 404);
    const stub = env.HUB.get(env.HUB.idFromName("main"));
    return stub.fetch(new Request(`https://hub/${parts[0]}/${parts[2] || ""}`, request));
  },
};

export class Hub {
  constructor(state) {
    this.logic = new HubLogic(state.storage);
  }

  async fetch(request) {
    const url = new URL(request.url);
    const [kind, action] = url.pathname.split("/").filter(Boolean);
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: { "access-control-allow-origin": "*", "access-control-allow-headers": "*", "access-control-allow-methods": "POST, OPTIONS" } });
    if (request.method !== "POST") return json({ error: "Use POST" }, 405);
    let body;
    try { body = await request.json(); } catch { return kind === "mcp" ? json({ jsonrpc: "2.0", id: null, error: { code: -32700, message: "Parse error" } }, 400) : json({ error: "Bad JSON" }, 400); }
    try {
      if (kind === "mcp") {
        if (Array.isArray(body)) {
          const out = (await Promise.all(body.map((m) => this.logic.mcp(m)))).filter(Boolean);
          return out.length ? json(out) : new Response(null, { status: 202 });
        }
        const out = await this.logic.mcp(body);
        return out ? json(out) : new Response(null, { status: 202 });
      }
      if (action === "ping") { await this.logic.seen(body.version); return json({ ok: true, name: "rigmaster-relay", clients: await this.logic.clients() }); }
      if (action === "clients") return json({ clients: await this.logic.clients() });
      if (action === "poll") return json({ job: await this.logic.poll(body.version) });
      if (action === "files") return json({ files: await this.logic.filesReady() });
      if (action === "file_part") return json(await this.logic.filePart(body.id, body.part));
      if (action === "file_done") return json(await this.logic.fileDone(body.id));
      if (action === "update") return json(await this.logic.update(body));
      return json({ error: "Not found" }, 404);
    } catch (e) {
      return json({ error: String(e.message || e) }, 400);
    }
  }
}
