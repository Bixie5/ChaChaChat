// ChaChaChat "push" Edge Function.
// Called by the database trigger for every new message. Sends a data-only,
// high-priority Firebase message carrying the ENCRYPTED message; the phone decrypts it.
//
// Secrets (Edge Functions -> Secrets):
//   FCM_SERVICE_ACCOUNT = the whole Firebase service-account JSON file
//   PUSH_SECRET         = the same value as 'x-push-secret' in supabase_push.sql
// "Verify JWT" must be OFF for this function (the trigger uses PUSH_SECRET instead).

import { createClient } from "npm:@supabase/supabase-js@2";

const sb = createClient(
  Deno.env.get("SUPABASE_URL")!,
  Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
);

let cached: { token: string; exp: number } | null = null;

const b64url = (b: Uint8Array | string) =>
  btoa(typeof b === "string" ? b : String.fromCharCode(...b))
    .replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

async function googleToken(sa: { client_email: string; private_key: string }) {
  const now = Math.floor(Date.now() / 1000);
  if (cached && cached.exp > now + 60) return cached.token;
  const header = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = b64url(JSON.stringify({
    iss: sa.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: now, exp: now + 3600,
  }));
  const pem = sa.private_key.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const der = Uint8Array.from(atob(pem), (c) => c.charCodeAt(0));
  const key = await crypto.subtle.importKey(
    "pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"],
  );
  const sig = new Uint8Array(await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(`${header}.${claim}`),
  ));
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: `${header}.${claim}.${b64url(sig)}`,
    }),
  });
  const j = await res.json();
  if (!j.access_token) throw new Error("google auth failed: " + JSON.stringify(j));
  cached = { token: j.access_token, exp: now + (j.expires_in ?? 3600) };
  return cached.token;
}

// signed "decline" ticket: lets the ringing notification decline the call without opening the app
async function declineSig(id: string) {
  const k = await crypto.subtle.importKey("raw", new TextEncoder().encode(Deno.env.get("PUSH_SECRET")!),
    { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const s = await crypto.subtle.sign("HMAC", k, new TextEncoder().encode("decline:" + id));
  return [...new Uint8Array(s)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

// ---- calls: ring the callee's phone, or stop the ringing ----
async function callPush(c: Record<string, string>) {
  const { data: toks } = await sb.from("push_tokens").select("token").eq("user_id", c.callee);
  if (!toks?.length) return new Response("no tokens");
  const { data: who } = await sb.from("profiles").select("username").eq("id", c.caller).single();
  const sa = JSON.parse(Deno.env.get("FCM_SERVICE_ACCOUNT")!);
  const access = await googleToken(sa);
  const ringing = c.status === "ringing";
  const dsig = ringing ? await declineSig(String(c.id)) : "";
  await Promise.all(toks.map(({ token }) =>
    fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
      method: "POST",
      headers: { Authorization: `Bearer ${access}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        message: {
          token,
          android: { priority: "HIGH", ttl: ringing ? "45s" : "600s" },
          data: {
            type: ringing ? "call" : "call_end",
            call_id: String(c.id),
            caller: String(c.caller),
            name: String(who?.username ?? "someone"),
            media: String(c.kind),
            status: String(c.status),
            answered: c.answered_at ? "1" : "",
            dsig,
            durl: `${Deno.env.get("SUPABASE_URL")}/functions/v1/push`,
          },
        },
      }),
    })
  ));
  return new Response("ok");
}

// ---- group calls: ring every other member of the group, or stop the ringing ----
async function gcallPush(c: Record<string, string>) {
  const [{ data: g }, { data: who }, { data: mem }] = await Promise.all([
    sb.from("groups").select("name").eq("id", c.group_id).single(),
    sb.from("profiles").select("username").eq("id", c.started_by).single(),
    sb.from("group_members").select("user_id").eq("group_id", c.group_id),
  ]);
  const ids = (mem ?? []).map((m: { user_id: string }) => m.user_id).filter((u: string) => u !== c.started_by);
  if (!ids.length) return new Response("no members");
  const { data: toks } = await sb.from("push_tokens").select("token").in("user_id", ids);
  if (!toks?.length) return new Response("no tokens");
  const sa = JSON.parse(Deno.env.get("FCM_SERVICE_ACCOUNT")!);
  const access = await googleToken(sa);
  const ringing = c.status === "active";
  await Promise.all(toks.map(({ token }) =>
    fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
      method: "POST",
      headers: { Authorization: `Bearer ${access}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        message: {
          token,
          android: { priority: "HIGH", ttl: ringing ? "45s" : "600s" },
          data: {
            type: ringing ? "call" : "call_end",
            call_id: String(c.id),
            caller: String(c.started_by),
            name: String(g?.name ?? "group"),
            who: String(who?.username ?? "someone"),
            grp: "1",
            media: String(c.kind),
            status: ringing ? "ringing" : "ended",
            answered: "1",
          },
        },
      }),
    })
  ));
  return new Response("ok");
}

Deno.serve(async (req) => {
  let body: any = null;
  try { body = await req.clone().json(); } catch { /* not json */ }
  if (body?.decline) {                       // from the phone's notification: proven by the signature, not the header
    const { id, sig } = body.decline;
    if (!id || !sig || sig !== await declineSig(String(id))) return new Response("unauthorized", { status: 401 });
    await sb.from("calls").update({ status: "declined", ended_at: new Date().toISOString() }).eq("id", id).eq("status", "ringing");
    return new Response("ok");
  }
  if (req.headers.get("x-push-secret") !== Deno.env.get("PUSH_SECRET")) {
    return new Response("unauthorized", { status: 401 });
  }
  try {
    body = await req.json();
    if (body.call) return await callPush(body.call);
    if (body.gcall) return await gcallPush(body.gcall);
    const m = body.record;
    if (!m?.recipient) return new Response("skip");

    const [{ data: toks }, { data: snd }] = await Promise.all([
      sb.from("push_tokens").select("token").eq("user_id", m.recipient),
      sb.from("profiles").select("username, public_key").eq("id", m.sender).single(),
    ]);
    if (!toks?.length || !snd) return new Response("no tokens");

    const sa = JSON.parse(Deno.env.get("FCM_SERVICE_ACCOUNT")!);
    const access = await googleToken(sa);
    // FCM data limit is 4 KB; very long texts are sent without the body ("new message").
    const small = (m.ciphertext?.length ?? 0) < 3000;

    await Promise.all(toks.map(async ({ token }) => {
      const r = await fetch(
        `https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`,
        {
          method: "POST",
          headers: { Authorization: `Bearer ${access}`, "Content-Type": "application/json" },
          body: JSON.stringify({
            message: {
              token,
              android: { priority: "HIGH", ttl: "86400s" },
              data: {
                id: String(m.id),
                sender: String(m.sender),
                name: String(snd.username),
                px: String(snd.public_key?.x ?? ""),
                py: String(snd.public_key?.y ?? ""),
                iv: small ? String(m.iv) : "",
                ct: small ? String(m.ciphertext) : "",
                at: String(m.created_at),
              },
            },
          }),
        },
      );
      if (r.status === 404 || r.status === 400) {
        const t = await r.text();
        if (t.includes("UNREGISTERED") || t.includes("not a valid FCM registration token")) {
          await sb.from("push_tokens").delete().eq("token", token);
        }
      }
    }));
    return new Response("ok");
  } catch (e) {
    console.error(e);
    return new Response(String(e), { status: 500 });
  }
});
