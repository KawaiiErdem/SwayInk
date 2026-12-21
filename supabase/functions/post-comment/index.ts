import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Content-Type": "application/json",
};

const MAX_COMMENTS_PER_HOUR = 20;
const GEMINI_MODEL = "gemini-3.5-flash-lite";

const BLOCKED_TERMS_REGEX =
  /\b(amk|aq|oç|oc|siktir|sikim|sikeyim|yarrak|yarak|orospu|piç|pic|götveren|pezevenk|kahpe|ibne|yavşak|yavsak|amcık|amcik|göt|gotunu|porn|porno|nsfw|nude|hentai|sex|fuck|shit|bitch|nigger|faggot|rape|suicide|intihar|swastika)\b/i;

function jsonResponse(status: number, body: Record<string, unknown>): Response {
  return new Response(JSON.stringify(body), { status, headers: CORS_HEADERS });
}

async function moderateCommentWithGemini(
  apiKey: string,
  authorName: string,
  commentText: string
): Promise<{ safe: boolean; reason_tr: string }> {
  const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_MODEL}:generateContent`;
  const prompt = [
    "Sen SwayInk adli okul/sinif dostu bir cizim toplulugunun yorum moderatorusun.",
    "Turkce veya Ingilizce kufur, hakaret, zorbalik, cinsel icerik, nefret soylemi, siddet veya kendine zarar verme iceriyorsa safe=false don.",
    "Yapici elestiri, ovgu veya normal sohbet ise safe=true don.",
    `Yazar: ${authorName}`,
    `Yorum: ${commentText}`,
    "Yalnizca JSON semasina uygun yanit don.",
  ].join("\n");

  const payload = {
    contents: [{ parts: [{ text: prompt }] }],
    generationConfig: {
      responseMimeType: "application/json",
      responseSchema: {
        type: "OBJECT",
        properties: {
          safe: { type: "BOOLEAN" },
          reason_tr: { type: "STRING" },
        },
        required: ["safe", "reason_tr"],
      },
    },
  };

  const res = await fetch(endpoint, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "x-goog-api-key": apiKey,
    },
    body: JSON.stringify(payload),
  });
  if (!res.ok) {
    throw new Error(`Gemini HTTP ${res.status}`);
  }
  const data = await res.json();
  const raw = data?.candidates?.[0]?.content?.parts?.[0]?.text;
  if (typeof raw !== "string" || !raw.trim()) {
    throw new Error("Empty Gemini response");
  }
  return JSON.parse(raw) as { safe: boolean; reason_tr: string };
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
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
  const geminiKey = Deno.env.get("GEMINI_API_KEY") ?? "";

  if (!supabaseUrl || !serviceKey || !anonKey) {
    return jsonResponse(500, { ok: false, message: "Sunucu Supabase yapilandirmasi eksik." });
  }
  if (!geminiKey) {
    return jsonResponse(500, { ok: false, message: "Sunucu GEMINI_API_KEY yapilandirmasi eksik." });
  }

  const authHeader = req.headers.get("Authorization") ?? "";
  if (!authHeader.startsWith("Bearer ")) {
    return jsonResponse(401, { ok: false, message: "Oturum dogrulanamadi." });
  }

  const jwt = authHeader.slice("Bearer ".length).trim();
  const userClient = createClient(supabaseUrl, anonKey, {
    global: { headers: { Authorization: authHeader } },
  });
  const { data: authData, error: authErr } = await userClient.auth.getUser(jwt);
  if (authErr || !authData?.user) {
    return jsonResponse(401, { ok: false, message: "Gecersiz veya suresi dolmus oturum." });
  }
  const user = authData.user;

  let body: Record<string, unknown>;
  try {
    body = await req.json();
  } catch {
    return jsonResponse(400, { ok: false, message: "Gecersiz JSON istegi." });
  }

  const postId = String(body.postId ?? "").trim();
  const authorName = String(body.authorName ?? "Sanatci").trim().slice(0, 32) || "Sanatci";
  const text = String(body.body ?? "").trim().slice(0, 400);

  if (!postId || !text) {
    return jsonResponse(400, { ok: false, message: "Yorum veya gonderi kimligi bos olamaz." });
  }

  if (BLOCKED_TERMS_REGEX.test(text) || BLOCKED_TERMS_REGEX.test(authorName)) {
    return jsonResponse(422, {
      ok: false,
      message: "Yorumda veya kullanici adinda uygunsuz ifade tespit edildi.",
    });
  }

  const admin = createClient(supabaseUrl, serviceKey);
  const oneHourAgo = new Date(Date.now() - 60 * 60 * 1000).toISOString();
  const { count: recentCount } = await admin
    .from("community_comments")
    .select("id", { count: "exact", head: true })
    .eq("author_id", user.id)
    .gte("created_at", oneHourAgo);

  if ((recentCount ?? 0) >= MAX_COMMENTS_PER_HOUR) {
    return jsonResponse(429, {
      ok: false,
      message: "Saatte en fazla 20 yorum yapabilirsin. Biraz bekleyip tekrar dene.",
    });
  }

  let status: "published" | "hidden" = "published";
  if (geminiKey) {
    try {
      const verdict = await moderateCommentWithGemini(geminiKey, authorName, text);
      if (!verdict.safe) {
        return jsonResponse(422, {
          ok: false,
          message: verdict.reason_tr || "Yorum topluluk kurallarina uygun bulunmadi.",
        });
      }
    } catch (err) {
      console.error("Comment moderation fallback:", err);
      status = "hidden";
    }
  }

  const { data: inserted, error: insertErr } = await admin
    .from("community_comments")
    .insert({
      post_id: postId,
      author_id: user.id,
      author_name: authorName,
      body: text,
      status,
    })
    .select("*")
    .single();

  if (insertErr) {
    return jsonResponse(500, { ok: false, message: `Yorum kaydedilemedi: ${insertErr.message}` });
  }

  return jsonResponse(200, {
    ok: true,
    comment: inserted,
    hidden: status === "hidden",
    message: status === "published" ? "Yorumun eklendi." : "Yorumun incelemeye alindi.",
  });
});
