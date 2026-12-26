# Rig Master relay

A tiny Cloudflare Worker that lets an AI (Claude or any assistant that accepts a remote MCP link) send video requests to the Rig Master app on your phone.

```
AI  --MCP-->  this relay (queue)  <--polls--  Rig Master app  (does the work on the phone)
```

The relay never sees your API keys or your videos. It only keeps the list of requests and their status.

## Set up (phone browser is enough)

1. In the app: **Home -> Claude Connection -> Make secret**, then **Copy secret**.
2. Cloudflare dashboard -> **Workers & Pages -> Create -> Import a repository** -> pick this repo, branch `claude/rig-master-step1` (or main later), **Root directory: `relay`**. Deploy command: `npx wrangler deploy`.
3. Open the new worker -> **Settings -> Variables and Secrets -> Add** -> type **Secret**, name `TOKEN`, value = the secret from step 1. Save and deploy.
4. Copy the worker address (like `rigmaster-relay.yourname.workers.dev`) into the app, tap **Save and test**. It should say Connected.
5. In Claude: **Settings -> Connectors -> Add custom connector**, paste the link the app shows (it ends with `/mcp/<secret>`).

Anyone who has the link can send requests, so treat it like a password. To change it, make a new secret in the app and in Cloudflare.

## Tools the AI sees

`request_video`, `request_rig`, `get_request`, `list_requests`, `cancel_request`, `app_status`.
The phone app must be open to work on a request. The video stays on the phone in Movies/RigMaster.

## Test

`node --test test/hub.test.mjs`
