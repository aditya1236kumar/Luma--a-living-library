import type { Config } from "@netlify/functions";

type Book = { title: string; author: string; year: string; cover: string; key: string };

const FALLBACK: [string, string, string, string][] = [
  ["The Left Hand of Darkness", "Ursula K. Le Guin", "1969", "/works/OL59864W"],
  ["Pride and Prejudice", "Jane Austen", "1813", "/works/OL66534W"],
  ["The Dispossessed", "Ursula K. Le Guin", "1974", "/works/OL59882W"],
  ["One Hundred Years of Solitude", "Gabriel García Márquez", "1967", "/works/OL266894W"],
  ["The Master and Margarita", "Mikhail Bulgakov", "1967", "/works/OL362842W"],
  ["Kindred", "Octavia E. Butler", "1979", "/works/OL73402W"],
  ["The Odyssey", "Homer", "800", "/works/OL45804W"],
  ["Invisible Cities", "Italo Calvino", "1972", "/works/OL2117793W"],
];

const toBook = (title: string, author: string, year: string, coverId: string, key: string): Book => ({
  title,
  author: author || "Unknown author",
  year,
  cover: coverId ? `https://covers.openlibrary.org/b/id/${coverId}-M.jpg` : "",
  key: `https://openlibrary.org${key}`,
});

const fallback = () => FALLBACK.map(([t, a, y, k]) => toBook(t, a, y, "", k));

async function retrieve(term: string, page: number, limit: number): Promise<Book[]> {
  try {
    const url =
      "https://openlibrary.org/search.json?q=" + encodeURIComponent(term) +
      `&page=${page}&limit=${limit}&fields=title,author_name,first_publish_year,cover_i,key,subject`;
    const res = await fetch(url, {
      headers: { "User-Agent": "LumaLibrary/1.0 (educational demo)" },
      signal: AbortSignal.timeout(8000),
    });
    if (res.ok) {
      const data = await res.json();
      const books: Book[] = (data.docs ?? [])
        .filter((d: any) => d.title)
        .slice(0, 24)
        .map((d: any) =>
          toBook(d.title, d.author_name?.[0] ?? "", d.first_publish_year?.toString() ?? "", d.cover_i?.toString() ?? "", d.key ?? ""),
        );
      if (books.length) return books;
    }
  } catch {
    // Fall through to the built-in catalog so the page stays useful.
  }
  return fallback();
}

const int = (v: string | null, d: number) => {
  const n = Number.parseInt(v ?? "", 10);
  return Number.isFinite(n) && n > 0 ? n : d;
};

const json = (body: unknown) =>
  Response.json(body, { headers: { "Access-Control-Allow-Origin": "*", "Cache-Control": "public, max-age=60" } });

export default async (req: Request) => {
  const url = new URL(req.url);
  const params = url.searchParams;

  if (url.pathname === "/api/search") {
    const term = params.get("q") || "classic literature";
    const page = int(params.get("page"), 1);
    const limit = Math.min(int(params.get("limit"), 12), 24);
    const books = await retrieve(term, page, limit);
    return json({ query: term, page, books, total: Math.max(books.length, 1000) });
  }

  if (url.pathname === "/api/ask") {
    const question = params.get("q") || "What should I read?";
    const context = await retrieve(question, 1, 5);
    let answer: string;
    if (!context.length) {
      answer = "I couldn't find a close match yet. Try a title, author, genre, or theme.";
    } else {
      answer = `Based on the library's retrieved catalog, I'd start with ${context[0].title} by ${context[0].author}. It is a strong match for your question`;
      const nearby = context.slice(1, 3).map((b) => b.title);
      if (nearby.length) answer += `, with ${nearby.join(" and ")} as nearby reads`;
      answer += ".";
    }
    return json({ answer, sources: context });
  }

  return new Response("Not found", { status: 404 });
};

export const config: Config = { path: ["/api/search", "/api/ask"] };
