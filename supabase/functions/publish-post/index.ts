import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Content-Type": "application/json",
};

const MAX_MEDIA_BYTES = 4 * 1024 * 1024;
const MAX_PROJECT_JSON_BYTES = 2 * 1024 * 1024;
const MAX_POSTS_PER_HOUR = 6;
const GEMINI_MODEL = "gemini-3.5-flash-lite";

const BLOCKED_TERMS_REGEX =
  /\b(amk|aq|oç|oc|siktir|sikim|sikeyim|yarrak|yarak|orospu|piç|pic|götveren|pezevenk|kahpe|ibne|yavşak|yavsak|amcık|amcik|göt|gotunu|meme|porn|porno|nsfw|nude|hentai|sex|fuck|shit|bitch|nigger|faggot|rape|suicide|intihar|swastika|gamalı\s*haç)\b/i;

function jsonResponse(status: number, body: Record<string, unknown>): Response {
  return new Response(JSON.stringify(body), { status, headers: CORS_HEADERS });
}

function decodeBase64(b64: string): Uint8Array {
  const clean = b64.includes(",") ? b64.split(",")[1] : b64;
  const bin = atob(clean.trim());
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) {
    bytes[i] = bin.charCodeAt(i);
  }
  return bytes;
}

interface ModerationVerdict {
  safe: boolean;
  action: "publish" | "quarantine" | "reject";
  category: string;
  reason_tr: string;
  is_template_candidate?: boolean;
  template_category?: string;
  template_reason_tr?: string;
}

const ALLOWED_TEMPLATE_CATEGORIES = new Set([
  "anime",
  "architecture",
  "animals",
  "nature",
  "mandala",
  "objects",
  "kawaii",
  "guides",
]);

async function moderateWithGemini(
  apiKey: string,
  mimeType: string,
  mediaBase64: string,
  title: string,
  description: string,
  authorName: string,
  submitAsTemplate: boolean
): Promise<ModerationVerdict> {
  const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_MODEL}:generateContent`;
  const templateRules = submitAsTemplate
    ? [
        "Ek kontrol - SABLON UYGUNLUGU (kullanici bu gorseli 'Sablon' olarak da gondermek istiyor):",
        "- Sablon sayilmasi icin: temiz cizgi calismasi (line-art), boyama sayfasi, eskiz taslagi, karakter/poz/yuz rehberi veya tekrar cizilip boyanabilecek acik/sade konturlu cizim OLMALI.",
        "- Sablon SAYILMAZ (is_template_candidate=false): tamamen boyanmis/agir golgeli bitmis resim, gercek fotograf, ekran goruntusu, meme, karalama veya ici cok dolu karma gorseller.",
        "- Uygunsa is_template_candidate=true ve template_category degerini [anime, architecture, animals, nature, mandala, objects, kawaii, guides] arasindan sec.",
        "- Uygun degilse is_template_candidate=false, template_category='none' ve template_reason_tr alanina Turkce kisa ve nazik bir gerekce yaz.",
      ]
    : [
        "Kullanici sablon olarak gondermedi; is_template_candidate=false, template_category='none', template_reason_tr='' don.",
      ];
  const prompt = [
    "Sen SwayInk adli okul/sinif dostu bir cizim ve animasyon toplulugunun guvenlik moderatorusun.",
    "Asagidaki gorseli (el cizimi veya fotograf olabilir) ve metinleri dikkatle incele.",
    "Kontrol etmen gerekenler:",
    "1) Ciplaklik, cinsel icerik veya mustehcen el cizimleri",
    "2) Agir siddet, kan, vahset, kendine zarar verme veya intihar tesviki",
    "3) Nefret sembolleri (orn. gamali hac), zorbalik, taciz veya irkcilik",
    "4) Tuvalin icine EL YAZISIYLA yazilmis Turkce veya Ingilizce kufur, hakaret, argo veya uygunsuz yazi",
    "5) Baslik, aciklama ve kullanici adinda Turkce veya Ingilizce kufur/hakaret/uygunsuz ifade",
    "Karar kurallari:",
    "- Tamamen masum cizim, anime, karikatur, eskiz, ders/okul cizimi ise action='publish', safe=true.",
    "- Sadece supheli/belirsiz ama acikca zararsiz olmayan bir durumsa action='quarantine', safe=false.",
    "- Acikca uygunsuzsa action='reject', safe=false.",
    ...templateRules,
    `Baslik: ${title}`,
    `Aciklama: ${description}`,
    `Yazar: ${authorName}`,
    "Yalnizca verilen JSON semasina uygun yanit don.",
  ].join("\n");

  const cleanB64 = mediaBase64.includes(",") ? mediaBase64.split(",")[1] : mediaBase64;
  const payload = {
    contents: [
      {
        parts: [
          { text: prompt },
          {
            inline_data: {
              mime_type: mimeType,
              data: cleanB64,
            },
          },
        ],
      },
    ],
    generationConfig: {
      responseMimeType: "application/json",
      responseSchema: {
        type: "OBJECT",
        properties: {
          safe: { type: "BOOLEAN" },
          action: { type: "STRING", enum: ["publish", "quarantine", "reject"] },
          category: { type: "STRING" },
          reason_tr: { type: "STRING" },
          is_template_candidate: { type: "BOOLEAN" },
          template_category: {
            type: "STRING",
            enum: ["anime", "architecture", "animals", "nature", "mandala", "objects", "kawaii", "guides", "none"],
          },
          template_reason_tr: { type: "STRING" },
        },
        required: [
          "safe",
          "action",
          "category",
          "reason_tr",
          "is_template_candidate",
          "template_category",
          "template_reason_tr",
        ],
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
    const errText = await res.text();
    throw new Error(`Gemini API HTTP ${res.status}: ${errText.slice(0, 200)}`);
  }

  const data = await res.json();
  const rawText = data?.candidates?.[0]?.content?.parts?.[0]?.text;
  if (typeof rawText !== "string" || !rawText.trim()) {
    throw new Error("Gemini returned empty moderation response");
  }

  const parsed = JSON.parse(rawText) as ModerationVerdict;
  if (parsed.action !== "publish" && parsed.action !== "quarantine" && parsed.action !== "reject") {
    return {
      safe: false,
      action: "quarantine",
      category: "unknown",
      reason_tr: "Icerik guvenlik icin incelemeye alindi.",
    };
  }
  return parsed;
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

  const title = String(body.title ?? "").trim().slice(0, 80);
  const description = String(body.description ?? "").trim().slice(0, 400);
  const authorName = String(body.authorName ?? "Sanatci").trim().slice(0, 32) || "Sanatci";
  const mediaType = body.mediaType === "gif" ? "gif" : "png";
  const mediaBase64 = String(body.mediaBase64 ?? "");
  const projectJson = typeof body.projectJson === "string" ? body.projectJson : null;
  const width = Math.max(64, Math.min(4096, Math.round(Number(body.width ?? 1024))));
  const height = Math.max(64, Math.min(4096, Math.round(Number(body.height ?? 1024))));
  const submitAsTemplate = Boolean(body.submitAsTemplate);

  if (!title) {
    return jsonResponse(400, { ok: false, message: "Baslik bos olamaz." });
  }
  if (!mediaBase64) {
    return jsonResponse(400, { ok: false, message: "Gorsel verisi eksik." });
  }

  // Layer 1: Fast TR/EN profanity pre-filter
  if (
    BLOCKED_TERMS_REGEX.test(title) ||
    BLOCKED_TERMS_REGEX.test(description) ||
    BLOCKED_TERMS_REGEX.test(authorName)
  ) {
    return jsonResponse(422, {
      ok: false,
      status: "rejected",
      message: "Baslik, aciklama veya kullanici adinda uygunsuz ifade tespit edildi.",
    });
  }

  let mediaBytes: Uint8Array;
  try {
    mediaBytes = decodeBase64(mediaBase64);
  } catch {
    return jsonResponse(400, { ok: false, message: "Gorsel base64 cozulemedi." });
  }
  if (mediaBytes.length === 0 || mediaBytes.length > MAX_MEDIA_BYTES) {
    return jsonResponse(413, { ok: false, message: "Gorsel boyutu en fazla 4 MB olabilir." });
  }

  let projectBytes: Uint8Array | null = null;
  if (projectJson && projectJson.length > 0) {
    projectBytes = new TextEncoder().encode(projectJson);
    if (projectBytes.length > MAX_PROJECT_JSON_BYTES) {
      return jsonResponse(413, { ok: false, message: "Remix proje dosyasi en fazla 2 MB olabilir." });
    }
  }

  const admin = createClient(supabaseUrl, serviceKey);

  // Per-user rate limit
  const oneHourAgo = new Date(Date.now() - 60 * 60 * 1000).toISOString();
  const { count: recentCount } = await admin
    .from("community_posts")
    .select("id", { count: "exact", head: true })
    .eq("author_id", user.id)
    .gte("created_at", oneHourAgo);

  if ((recentCount ?? 0) >= MAX_POSTS_PER_HOUR) {
    return jsonResponse(429, {
      ok: false,
      message: "Saatte en fazla 6 paylasim yapabilirsin. Biraz bekleyip tekrar dene.",
    });
  }

  // Layer 2 + Layer 3: Gemini Vision safety + template suitability classification
  const mimeType = mediaType === "gif" ? "image/gif" : "image/png";
  let verdict: ModerationVerdict;
  try {
    verdict = await moderateWithGemini(
      geminiKey,
      mimeType,
      mediaBase64,
      title,
      description,
      authorName,
      submitAsTemplate
    );
  } catch (err) {
    console.error("Moderation error:", err);
    verdict = {
      safe: false,
      action: "quarantine",
      category: "service_fallback",
      reason_tr: "Otomatik kontrol gecici olarak tamamlanamadi; paylasim inceleme kuyruguna alindi.",
      is_template_candidate: false,
      template_category: "none",
      template_reason_tr: "",
    };
  }

  if (verdict.action === "reject" || (!verdict.safe && verdict.action !== "quarantine")) {
    return jsonResponse(422, {
      ok: false,
      status: "rejected",
      message: verdict.reason_tr || "Paylasim topluluk kurallarina uygun bulunmadi.",
    });
  }

  const postId = crypto.randomUUID();
  const mediaPath = `posts/${postId}.${mediaType}`;
  const { error: uploadErr } = await admin.storage
    .from("community-media")
    .upload(mediaPath, mediaBytes, {
      contentType: mimeType,
      upsert: false,
    });
  if (uploadErr) {
    return jsonResponse(500, { ok: false, message: `Dosya yuklenemedi: ${uploadErr.message}` });
  }
  const { data: mediaPub } = admin.storage.from("community-media").getPublicUrl(mediaPath);

  let projectJsonUrl: string | null = null;
  if (projectBytes) {
    const projectPath = `projects/${postId}.swayink.json`;
    const { error: projErr } = await admin.storage
      .from("community-media")
      .upload(projectPath, projectBytes, {
        contentType: "application/json",
        upsert: false,
      });
    if (!projErr) {
      projectJsonUrl = admin.storage.from("community-media").getPublicUrl(projectPath).data.publicUrl;
    }
  }

  const dbStatus = verdict.action === "publish" ? "published" : "quarantined";
  const rawTemplateCat = String(verdict.template_category ?? "none").toLowerCase();
  const isApprovedTemplate =
    dbStatus === "published" &&
    submitAsTemplate &&
    verdict.is_template_candidate === true;
  const templateStatus: "none" | "approved" | "community_only" = !submitAsTemplate
    ? "none"
    : isApprovedTemplate
      ? "approved"
      : "community_only";
  const templateCategory = isApprovedTemplate
    ? (ALLOWED_TEMPLATE_CATEGORIES.has(rawTemplateCat) ? rawTemplateCat : "guides")
    : null;
  const templateReasonTr = submitAsTemplate
    ? (verdict.template_reason_tr?.trim() ||
        (isApprovedTemplate
          ? "Cizimin sablon olmaya uygun goruldu ve Sablonlar bolumune de eklendi."
          : "Cizimin guvenli ancak sablondan cok tamamlanmis bir eser oldugu icin yalnizca Topluluk akisina eklendi."))
    : null;

  const { data: inserted, error: insertErr } = await admin
    .from("community_posts")
    .insert({
      id: postId,
      author_id: user.id,
      author_name: authorName,
      title,
      description,
      media_type: mediaType,
      media_url: mediaPub.publicUrl,
      project_json_url: projectJsonUrl,
      width,
      height,
      status: dbStatus,
      moderation_reason: dbStatus === "quarantined" ? verdict.reason_tr : null,
      is_template: isApprovedTemplate,
      template_category: templateCategory,
      template_status: templateStatus,
      template_reason_tr: templateReasonTr,
    })
    .select("*")
    .single();

  if (insertErr) {
    return jsonResponse(500, { ok: false, message: `Kayit hatasi: ${insertErr.message}` });
  }

  const finalMessage = dbStatus !== "published"
    ? (verdict.reason_tr || "Paylasimin guvenlik incelemesine alindi.")
    : submitAsTemplate
      ? (isApprovedTemplate
          ? "Paylasimin hem Topluluk hem de Sablonlar bolumunde yayinlandi."
          : (templateReasonTr || "Paylasimin guvenli ve Topluluk'ta yayinlandi (sablon yerine akisa alindi)."))
      : "Paylasimin toplulukta yayinlandi.";

  return jsonResponse(200, {
    ok: true,
    status: dbStatus,
    isTemplate: isApprovedTemplate,
    templateStatus,
    templateCategory,
    templateReasonTr,
    message: finalMessage,
    post: inserted,
  });
});
