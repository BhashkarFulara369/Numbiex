import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "access-control-allow-origin": "*",
  "access-control-allow-headers": "authorization, apikey, content-type",
  "access-control-allow-methods": "POST, OPTIONS",
};
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), {
  status, headers: { ...cors, "content-type": "application/json", "cache-control": "no-store" },
});

Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (request.method !== "POST") return json({ error: "POST required" }, 405);
  try {
    const { token } = await request.json();
    if (typeof token !== "string" || !/^[a-f0-9]{64}$/i.test(token)) return json({ error: "Share not found or revoked" }, 404);
    const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(token.toLowerCase()));
    const tokenHash = Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0")).join("");
    const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: share, error: shareError } = await admin.from("numbiex_shares")
      .select("experiment_id,owner_id,revoked_at").eq("token_hash", tokenHash).is("revoked_at", null).maybeSingle();
    if (shareError || !share) return json({ error: "Share not found or revoked" }, 404);
    const { data: experiment, error: experimentError } = await admin.from("numbiex_experiments")
      .select("id,title,note,created_at").eq("id", share.experiment_id).eq("owner_id", share.owner_id).single();
    if (experimentError || !experiment) return json({ error: "Share not found or revoked" }, 404);
    const { data: runs, error: runsError } = await admin.from("numbiex_runs")
      .select("id,label,note,object_path").eq("experiment_id", experiment.id).eq("owner_id", share.owner_id).order("run_order");
    if (runsError || !runs || runs.length !== 2) return json({ error: "Published recordings are unavailable" }, 404);

    const signedRuns = [];
    for (const run of runs) {
      const { data, error } = await admin.storage.from("numbiex-recordings")
        .createSignedUrl(run.object_path, 300, { download: `${run.label.replace(/[^a-z0-9-_ ]/gi, "_")}.nmbx` });
      if (error || !data?.signedUrl) return json({ error: "A recording could not be opened" }, 503);
      signedRuns.push({ id: run.id, label: run.label, note: run.note, downloadUrl: data.signedUrl, expiresInSeconds: 300 });
    }
    return json({ experiment, runs: signedRuns, downloadUrlsExpireInSeconds: 300 });
  } catch {
    return json({ error: "Share could not be loaded" }, 400);
  }
});
