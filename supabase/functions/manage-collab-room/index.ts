import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Content-Type": "application/json",
};

const ROOM_TTL_SECONDS = 90;
const BLOCKED_TERMS_REGEX =
  /\b(amk|aq|oç|oc|siktir|sikim|sikeyim|yarrak|yarak|orospu|piç|pic|götveren|pezevenk|kahpe|ibne|yavşak|yavsak|amcık|amcik|göt|gotunu|porn|porno|nsfw|nude|hentai|sex|fuck|shit|bitch|nigger|faggot|rape|suicide|intihar|swastika|gamalı\s*haç)\b/i;

function jsonResponse(status: number, body: Record<string, unknown>): Response {
  return new Response(JSON.stringify(body), { status, headers: CORS_HEADERS });
}

async function sha256Hex(input: string): Promise<string> {
  const data = new TextEncoder().encode(input);
  const digest = await crypto.subtle.digest("SHA-256", data);
  const bytes = new Uint8Array(digest);
  let out = "";
  for (let i = 0; i < bytes.length; i++) {
    out += bytes[i].toString(16).padStart(2, "0");
  }
  return out;
}

function generateSecret(): string {
  const bytes = new Uint8Array(24);
  crypto.getRandomValues(bytes);
  let out = "";
  for (let i = 0; i < bytes.length; i++) {
    out += bytes[i].toString(16).padStart(2, "0");
  }
  return out;
}

function sanitizeRoomCode(raw: unknown): string {
  return String(raw ?? "")
    .trim()
    .toUpperCase()
    .replace(/[^A-Z0-9-]/g, "")
    .slice(0, 20);
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: CORS_HEADERS });
  }
  if (req.method !== "POST") {
    return jsonResponse(405, { ok: false, message: "Yalnizca POST desteklenir." });
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
  if (!supabaseUrl || !serviceKey) {
    return jsonResponse(500, { ok: false, message: "Sunucu Supabase yapilandirmasi eksik." });
  }

  let body: Record<string, unknown>;
  try {
    body = await req.json();
  } catch {
    return jsonResponse(400, { ok: false, message: "Gecersiz JSON istegi." });
  }

  const action = String(body.action ?? "").trim().toLowerCase();
  const roomCode = sanitizeRoomCode(body.roomCode);
  if (roomCode.length < 4) {
    return jsonResponse(400, { ok: false, message: "Gecersiz oda kodu." });
  }

  const admin = createClient(supabaseUrl, serviceKey);

  // Best-effort cleanup of stale expired rooms
  await admin
    .from("public_collab_rooms")
    .delete()
    .lt("expires_at", new Date().toISOString());

  if (action === "create") {
    const roomName = String(body.roomName ?? "SwayInk Room").trim().slice(0, 60) || "SwayInk Room";
    const hostName = String(body.hostName ?? "Host").trim().slice(0, 32) || "Host";
    const currentCount = Math.max(1, Math.min(8, Math.round(Number(body.currentCount ?? 1))));
    const maxParticipants = Math.max(2, Math.min(8, Math.round(Number(body.maxParticipants ?? 4))));
    const hasPin = Boolean(body.hasPin);
    const canvasWidth = Math.max(64, Math.min(4096, Math.round(Number(body.canvasWidth ?? 1920))));
    const canvasHeight = Math.max(64, Math.min(4096, Math.round(Number(body.canvasHeight ?? 1080))));

    if (BLOCKED_TERMS_REGEX.test(roomName) || BLOCKED_TERMS_REGEX.test(hostName)) {
      return jsonResponse(422, {
        ok: false,
        message: "Oda adi veya kullanici adinda uygunsuz ifade tespit edildi.",
      });
    }

    // Prevent overriding an active room with another host's code
    const { data: existing } = await admin
      .from("public_collab_rooms")
      .select("room_code, expires_at")
      .eq("room_code", roomCode)
      .maybeSingle();

    if (existing && new Date(existing.expires_at).getTime() > Date.now()) {
      return jsonResponse(409, {
        ok: false,
        message: "Bu oda kodu su an aktif.",
      });
    }

    const hostSecret = generateSecret();
    const hostSecretHash = await sha256Hex(hostSecret);
    const now = new Date();
    const expiresAt = new Date(now.getTime() + ROOM_TTL_SECONDS * 1000);

    const { error } = await admin
      .from("public_collab_rooms")
      .upsert({
        room_code: roomCode,
        room_name: roomName,
        host_name: hostName,
        host_secret_hash: hostSecretHash,
        current_count: currentCount,
        max_participants: maxParticipants,
        has_pin: hasPin,
        canvas_width: canvasWidth,
        canvas_height: canvasHeight,
        updated_at: now.toISOString(),
        expires_at: expiresAt.toISOString(),
      });

    if (error) {
      return jsonResponse(500, { ok: false, message: `Oda yayinlanamadi: ${error.message}` });
    }

    return jsonResponse(200, {
      ok: true,
      roomCode,
      hostSecret,
      expiresAt: expiresAt.toISOString(),
      message: "Oda herkese acik listeye eklendi.",
    });
  }

  const hostSecret = String(body.hostSecret ?? "").trim();
  if (hostSecret.length < 16) {
    return jsonResponse(401, { ok: false, message: "Oda yonetim anahtari eksik." });
  }
  const secretHash = await sha256Hex(hostSecret);

  if (action === "heartbeat") {
    const currentCount = Math.max(1, Math.min(8, Math.round(Number(body.currentCount ?? 1))));
    const maxParticipants = Math.max(2, Math.min(8, Math.round(Number(body.maxParticipants ?? 4))));
    const now = new Date();
    const expiresAt = new Date(now.getTime() + ROOM_TTL_SECONDS * 1000);

    const { data: updated, error } = await admin
      .from("public_collab_rooms")
      .update({
        current_count: currentCount,
        max_participants: maxParticipants,
        updated_at: now.toISOString(),
        expires_at: expiresAt.toISOString(),
      })
      .eq("room_code", roomCode)
      .eq("host_secret_hash", secretHash)
      .select("room_code")
      .maybeSingle();

    if (error) {
      return jsonResponse(500, { ok: false, message: error.message });
    }
    if (!updated) {
      return jsonResponse(404, { ok: false, message: "Aktif oda bulunamadi." });
    }
    return jsonResponse(200, { ok: true, expiresAt: expiresAt.toISOString() });
  }

  if (action === "close") {
    const { error } = await admin
      .from("public_collab_rooms")
      .delete()
      .eq("room_code", roomCode)
      .eq("host_secret_hash", secretHash);

    if (error) {
      return jsonResponse(500, { ok: false, message: error.message });
    }
    return jsonResponse(200, { ok: true, message: "Oda listeden kaldirildi." });
  }

  return jsonResponse(400, { ok: false, message: "Bilinmeyen islem." });
});
