import type { Config } from "@netlify/functions";

type Book = { title: string; author: string; year: string; cover: string; key: string };

const toBook = (title: string, author: string, year: string, coverId: string, key: string): Book => ({
  title,
  author: author || "Unknown author",
  year,
  cover: coverId ? `https://covers.openlibrary.org/b/id/${coverId}-M.jpg` : "",
  key: `https://openlibrary.org${key}`,
});

async function retrieve(term: string, page: number, limit: number) {
  const params = new URLSearchParams({
    q: term, page: String(page), limit: String(limit), fields: "title,author_name,first_publish_year,cover_i,key",
  });
  const response = await fetch("https://openlibrary.org/search.json?" + params, {
    headers: { "User-Agent": "LumaLibrary/1.0" },
    signal: AbortSignal.timeout(8000),
  });
  if (!response.ok) throw new Error("Provider unavailable");
  const data = await response.json();
  if (!Array.isArray(data.docs)) throw new Error("Invalid response");
  const books: Book[] = [];
  for (const doc of data.docs) {
    if (books.length === limit) break;
    if (!doc?.title || typeof doc.title !== "string" || !/^\/works\/OL[0-9]+W$/.test(doc.key)) continue;
    const author = Array.isArray(doc.author_name) ? doc.author_name.join(", ") : "";
    books.push(toBook(doc.title, author, String(doc.first_publish_year ?? ""),
      Number.isInteger(doc.cover_i) ? String(doc.cover_i) : "", doc.key));
  }
  if (!books.length && data.docs.length) throw new Error("Invalid response");
  const count = data.numFound ?? data.num_found;
  return { books, total: Number.isSafeInteger(count) && count >= 0 ? count : null,
    totalExact: data.numFoundExact === true };
}

const int = (v: string | null, d: number) => {
  const n = Number.parseInt(v ?? "", 10);
  return Number.isFinite(n) && n > 0 ? n : d;
};

const json = (body: unknown) =>
  Response.json(body, { headers: { "Access-Control-Allow-Origin": "*", "Cache-Control": "no-store" } });

export default async (req: Request) => {
  const url = new URL(req.url);
  const params = url.searchParams;

  try {
    if (url.pathname === "/api/search") {
      const term = params.get("q") || "classic literature";
      const page = int(params.get("page"), 1);
      const limit = Math.min(int(params.get("limit"), 12), 24);
      return json({ query: term, page, ...await retrieve(term, page, limit) });
    }
    if (url.pathname === "/api/ask") {
      const { books } = await retrieve(params.get("q") || "What should I read?", 1, 5);
      return json({ answer: books.length ? "Catalog suggestions from Open Library." : "No matching books.", sources: books });
    }
  } catch {
    return Response.json({ error: "Catalog unavailable" }, { status: 502, headers: { "Cache-Control": "no-store" } });
  }
  return new Response("Not found", { status: 404 });
};

export const config: Config = { path: ["/api/search", "/api/ask"] };
