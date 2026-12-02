export interface Env {
  AI?: { run: (model: string, input: Record<string, unknown>) => Promise<{ translated_text?: string }> };
  TRANSLATE_KV?: KVNamespace;
}

const RATE_LIMIT_PER_MIN = 60;
const memWindow = new Map<string, { count: number; resetAt: number }>();

const LANGUAGES = [
  { code: "en", name: "English" },
  { code: "zh", name: "Chinese (Simplified)" },
  { code: "es", name: "Spanish" },
  { code: "fr", name: "French" },
  { code: "de", name: "German" },
  { code: "ja", name: "Japanese" },
  { code: "ko", name: "Korean" },
  { code: "pt", name: "Portuguese" },
  { code: "it", name: "Italian" },
  { code: "ru", name: "Russian" },
  { code: "ar", name: "Arabic" },
  { code: "hi", name: "Hindi" }
];

function checkRateLimit(ip: string): boolean {
  const now = Date.now();
  const entry = memWindow.get(ip);
  if (!entry || now > entry.resetAt) {
    memWindow.set(ip, { count: 1, resetAt: now + 60_000 });
    return true;
  }
  if (entry.count >= RATE_LIMIT_PER_MIN) return false;
  entry.count += 1;
  return true;
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    const ip = request.headers.get("CF-Connecting-IP") ?? "unknown";
    const cors = {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type"
    };

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: cors });
    }

    if (url.pathname === "/languages" && request.method === "GET") {
      return Response.json({ languages: LANGUAGES }, { headers: cors });
    }

    if (url.pathname === "/translate" && request.method === "POST") {
      if (!checkRateLimit(ip)) {
        return Response.json({ error: "Rate limit exceeded (60/min)" }, { status: 429, headers: cors });
      }
      const body = (await request.json().catch(() => ({}))) as {
        text?: string;
        source?: string;
        target?: string;
      };
      const text = (body.text ?? "").trim().slice(0, 4000);
      const source = body.source ?? "en";
      const target = body.target ?? "es";
      if (!text) {
        return Response.json({ error: "Missing text" }, { status: 400, headers: cors });
      }

      if (env.AI) {
        try {
          const out = await env.AI.run("@cf/meta/m2m100-1.2b", {
            text,
            source_lang: source,
            target_lang: target
          });
          if (out?.translated_text) {
            return Response.json({ translatedText: out.translated_text, engine: "workers-ai" }, { headers: cors });
          }
        } catch {
          // Fall through to MyMemory
        }
      }

      const mmUrl = `https://api.mymemory.translated.net/get?q=${encodeURIComponent(text)}&langpair=${encodeURIComponent(source)}|${encodeURIComponent(target)}`;
      const mmResp = await fetch(mmUrl);
      const mmJson = (await mmResp.json()) as { responseData?: { translatedText?: string } };
      return Response.json(
        {
          translatedText: mmJson?.responseData?.translatedText ?? "",
          engine: "mymemory"
        },
        { headers: cors }
      );
    }

    return Response.json({ error: "Not found" }, { status: 404, headers: cors });
  }
};
