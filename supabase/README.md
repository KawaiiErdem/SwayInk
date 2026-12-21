# SwayInk Topluluk (Supabase + Gemini Moderasyon) Kurulum Rehberi

Bu klasördeki SQL dosyası ve Edge Function'lar sayesinde SwayInk Topluluk sistemi tamamen ücretsiz katmanlarda güvenli şekilde çalışır. `GEMINI_API_KEY` yalnızca Supabase sunucusunda saklanır, APK veya Masaüstü uygulamasının içine **asla** gömülmez.

## 1. Ücretsiz Supabase Projesi Oluştur
1. https://supabase.com adresinde ücretsiz bir proje aç.
2. **Authentication → Sign In / Providers** bölümünden **Anonymous Sign-Ins** seçeneğini aç (böylece okul tahtalarında ve mobilde şifresiz anında kullanım çalışır; isteyen e-postasını da bağlar).
3. **SQL Editor** ekranına [001_community.sql](./migrations/001_community.sql) içeriğini yapıştırıp **Run** butonuna bas.

## 2. Ücretsiz Gemini API Anahtarı Al
1. https://aistudio.google.com/apikey adresinden ücretsiz bir Gemini API anahtarı oluştur.
2. Anahtarı sadece aşağıdaki Supabase gizli değişken (secret) komutuna ver.

## 3. Edge Function'ları Yayınla
Supabase CLI ile proje kök klasöründe:

```bash
supabase login
supabase link --project-ref <PROJE_REF_ID>
supabase secrets set GEMINI_API_KEY=<GEMINI_API_ANAHTARIN>
supabase functions deploy publish-post
supabase functions deploy post-comment
```

*(Supabase otomatik olarak `SUPABASE_URL`, `SUPABASE_ANON_KEY` ve `SUPABASE_SERVICE_ROLE_KEY` değişkenlerini fonksiyonlara sağlar.)*

## 4. SwayInk İçine Bağlama
Supabase **Project Settings → API** bölümünden şu iki **herkese açık** değeri alıp uygulamada Topluluk → Sunucu Ayarları penceresine girebilirsin (veya `SPenSettings.kt` içindeki `DEFAULT_COMMUNITY_SUPABASE_URL` ve `DEFAULT_COMMUNITY_SUPABASE_ANON_KEY` sabitlerine gömüp `v1.4.0` sürümünü derleyebiliriz):
- `Project URL` (ör. `https://xxxxxx.supabase.co`)
- `anon / publishable key` (kesinlikle `service_role` anahtarını **kullanma**)

## Moderasyon Akışı
1. **Metin Filtresi:** Hem istemcide hem sunucuda Türkçe/İngilizce küfür, hakaret ve argo kontrolü + kullanıcı başına hız sınırı (saatte 6 gönderi, 20 yorum).
2. **Gemini 3.5 Flash-Lite Görsel + Metin Kontrolü:** Elle çizilmiş uygunsuz çizimler, tuvalin içine yazılmış küfürler, nefret sembolleri ve şiddet/çıplaklık sunucuda taranır.
3. **Otomatik Karantina:** 3 farklı kullanıcı tarafından şikayet edilen gönderi tetikleyici (trigger) ile otomatik olarak `quarantined` durumuna alınır ve akıştan gizlenir.
