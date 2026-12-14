export interface Env {
  FEEDBACK_KV?: KVNamespace;
  GITHUB_TOKEN?: string;
  GITHUB_REPO?: string;
}

interface PollOption {
  id: string;
  label: string;
  votes: number;
}

interface Poll {
  id: string;
  title: string;
  description: string;
  options: PollOption[];
}

const DEFAULT_POLLS: Poll[] = [
  {
    id: "next-miniapp-v17",
    title: "Next major focus for Stuff?",
    description: "Optional community poll — only your vote count is recorded.",
    options: [
      { id: "maps-ar", label: "AR Walking Directions in Maps", votes: 0 },
      { id: "terminal", label: "Full Terminal Mini-App", votes: 0 },
      { id: "sync", label: "Optional Encrypted Sync", votes: 0 }
    ]
  }
];

const memPolls: Poll[] = structuredClone(DEFAULT_POLLS);
const rateMap = new Map<string, { count: number; resetAt: number }>();

function allowRate(ip: string, limit: number): boolean {
  const now = Date.now();
  const cur = rateMap.get(ip);
  if (!cur || now > cur.resetAt) {
    rateMap.set(ip, { count: 1, resetAt: now + 3600_000 });
    return true;
  }
  if (cur.count >= limit) return false;
  cur.count += 1;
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

    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: cors });

    if (url.pathname === "/polls" && request.method === "GET") {
      const stored = env.FEEDBACK_KV ? await env.FEEDBACK_KV.get("polls", "json") : null;
      return Response.json({ polls: stored ?? memPolls }, { headers: cors });
    }

    const voteMatch = url.pathname.match(/^\/polls\/([^/]+)\/vote$/);
    if (voteMatch && request.method === "POST") {
      if (!allowRate(ip, 30)) return Response.json({ error: "Rate limited" }, { status: 429, headers: cors });
      const pollId = decodeURIComponent(voteMatch[1]);
      const body = (await request.json().catch(() => ({}))) as { optionId?: string };
      const polls: Poll[] = (env.FEEDBACK_KV ? await env.FEEDBACK_KV.get("polls", "json") : null) ?? memPolls;
      const poll = polls.find((p) => p.id === pollId);
      const opt = poll?.options.find((o) => o.id === body.optionId);
      if (!poll || !opt) return Response.json({ error: "Poll/option not found" }, { status: 404, headers: cors });
      opt.votes += 1;
      if (env.FEEDBACK_KV) await env.FEEDBACK_KV.put("polls", JSON.stringify(polls));
      return Response.json({ poll }, { headers: cors });
    }

    if (url.pathname === "/submit" && request.method === "POST") {
      if (!allowRate(ip, 20)) return Response.json({ error: "Rate limit exceeded (20/hr)" }, { status: 429, headers: cors });
      const body = (await request.json().catch(() => ({}))) as {
        type?: string;
        title?: string;
        details?: string;
        device?: string;
        appVersion?: string;
      };
      const title = (body.title ?? "").trim().slice(0, 200);
      const details = (body.details ?? "").trim().slice(0, 4000);
      const kind = body.type === "bug" ? "bug" : "feature";
      if (!title || !details) return Response.json({ error: "Title and details required" }, { status: 400, headers: cors });

      const id = `${Date.now()}-${crypto.randomUUID().slice(0, 8)}`;
      const record = { id, kind, title, details, device: body.device ?? "", appVersion: body.appVersion ?? "", createdAt: new Date().toISOString() };
      if (env.FEEDBACK_KV) await env.FEEDBACK_KV.put(`submission:${id}`, JSON.stringify(record));

      if (env.GITHUB_TOKEN && env.GITHUB_REPO) {
        await fetch(`https://api.github.com/repos/${env.GITHUB_REPO}/issues`, {
          method: "POST",
          headers: {
            Authorization: `Bearer ${env.GITHUB_TOKEN}`,
            "User-Agent": "Stuff-Feedback-Worker",
            "Content-Type": "application/json"
          },
          body: JSON.stringify({
            title: `[${kind.toUpperCase()}] ${title}`,
            body: `${details}\n\n---\nDevice: ${record.device}\nVersion: ${record.appVersion}`,
            labels: [kind === "bug" ? "bug" : "enhancement"]
          })
        }).catch(() => {});
      }

      return Response.json({ ok: true, id }, { headers: cors });
    }

    return Response.json({ error: "Not found" }, { status: 404, headers: cors });
  }
};
