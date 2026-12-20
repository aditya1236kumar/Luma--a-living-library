package com.luma.books.discovery;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

@Component
final class OpenLibraryProvider implements BookProvider {
    private static final String FIELDS = "key,title,subject,author_name,author_key,first_publish_year,cover_i,cover_edition_key,"
            + "language,edition_count,editions,editions.key,editions.title,editions.isbn,editions.publisher,"
            + "editions.language,editions.publish_date,editions.ia";
    private final OpenLibraryClient client;

    OpenLibraryProvider(OpenLibraryClient client) { this.client = client; }

    @Override
    public String name() { return "openlibrary"; }

    @Override
    public boolean validId(String id) { return id.matches("OL[0-9]{1,15}W"); }

    @Override
    public Results search(Query query) {
        var filters = new ArrayList<String>();
        if (!query.q().isEmpty()) {
            String field = query.field().equals("all") ? "" : query.field() + ":";
            filters.add(field + quote(query.q()));
        }
        if (!query.genre().isEmpty()) filters.add("subject:" + quote(query.genre()));
        if (query.year() != null) filters.add("first_publish_year:" + query.year());
        if (!query.language().isEmpty()) filters.add("language:" + query.language());
        return find(String.join(" AND ", filters), query.page(), query.limit(), query.sort(),
                query.field().equals("isbn") ? query.q() : "");
    }

    private String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private Results find(String expression, int page, int limit, String sort, String isbn) {
        String order = switch (sort) {
            case "newest" -> "&sort=new";
            case "oldest" -> "&sort=old";
            default -> "";
        };
        var result = client.get("/search.json?q=" + URLEncoder.encode(expression, StandardCharsets.UTF_8)
                + "&fields=" + FIELDS + "&page=" + page + "&limit=" + limit + order);
        JsonNode docs = result.path("docs");
        if (!docs.isArray()) throw CatalogFailure.malformed();
        var works = new ArrayList<Work>();
        for (JsonNode row : docs) {
            if (works.size() == limit) break;
            Work work = work(row, isbn);
            if (work != null && works.stream().noneMatch(w -> w.id().equals(work.id()))) works.add(work);
        }
        if (!docs.isEmpty() && works.isEmpty()) throw CatalogFailure.malformed();
        var count = result.has("numFound") ? result.path("numFound") : result.path("num_found");
        Long total = count.isIntegralNumber() && count.canConvertToLong() && count.asLong() >= 0 ? count.asLong() : null;
        boolean exact = total != null && result.path("numFoundExact").asBoolean(false);
        if (exact && ((!works.isEmpty() && total < (long)(page-1)*limit + works.size())
                || (works.isEmpty() && total > (long)(page-1)*limit))) throw CatalogFailure.malformed();
        if (total != null && total == 0 && !works.isEmpty()) total = null;
        return new Results(List.copyOf(works), total, exact);
    }

    private Work work(JsonNode row, String requestedIsbn) {
        String id = identifier(row.path("key"), "/works/", "W");
        String title = text(row.path("title"));
        if (id == null || title == null) return null;
        var item = row.path("editions").path("docs").path(0);
        String editionId = identifier(item.path("key"), "/books/", "M");
        if (editionId == null) editionId = identifier(row.path("cover_edition_key"), "/books/", "M");
        String isbn = chooseIsbn(strings(item.path("isbn")), requestedIsbn);
        var edition = new Edition(editionId, text(item.path("title")), text(item.path("publish_date")),
                text(item.path("publisher")), isbn, null, languages(item.path("language")),
                archive(item.path("ia")));
        var authors = strings(row.path("author_name"));
        var keys = strings(row.path("author_key"));
        if (authors.size() != keys.size() || keys.stream().anyMatch(k -> !k.matches("OL[0-9]{1,15}A"))) {
            keys = List.of();
        }
        Integer year = positive(row.path("first_publish_year"));
        return new Work(id, title, authors, year != null && year <= 9999 ? year : null,
                positive(row.path("cover_i")), positive(row.path("edition_count")),
                languages(row.path("language")), edition, keys, subjects(row.path("subject")));
    }

    private static List<String> subjects(JsonNode field) {
        return strings(field).stream().filter(s -> s.length() <= 100 && s.chars().noneMatch(Character::isISOControl))
                .limit(20).toList();
    }

    @Override
    public Details details(String id, String isbn) {
        String query = "key:/works/" + id + (isbn.isEmpty() ? "" : " AND isbn:" + isbn);
        var match = find(query, 1, 1, "relevance", isbn).books();
        if (match.isEmpty()) throw CatalogFailure.missing();
        Work work = match.getFirst();
        if (!id.equals(work.id())) throw CatalogFailure.malformed();
        boolean partial = false;
        String description = null;
        List<String> subjects = List.of();
        try {
            var body = client.get("/works/" + id + ".json");
            if (!("/works/" + id).equals(text(body.path("key")))) throw CatalogFailure.malformed();
            var desc = body.path("description");
            description = text(desc.isObject() ? desc.path("value") : desc);
            subjects = strings(body.path("subjects")).stream().filter(s -> s.length() <= 120).limit(20).toList();
        } catch (CatalogFailure unavailable) {
            partial = true;
        }
        Edition edition = work.edition();
        if (edition.id() != null) {
            try {
                var data = client.get("/books/" + edition.id() + ".json");
                if (!("/books/" + edition.id()).equals(text(data.path("key")))) throw CatalogFailure.malformed();
                var numbers = new ArrayList<>(strings(data.path("isbn_13")));
                numbers.addAll(strings(data.path("isbn_10")));
                String number = chooseIsbn(numbers, isbn);
                var languages = languages(data.path("languages"));
                edition = new Edition(edition.id(), first(text(data.path("title")), edition.title()),
                        first(text(data.path("publish_date")), edition.date()),
                        first(text(data.path("publishers")), edition.publisher()), first(number, edition.isbn()),
                        positive(data.path("number_of_pages")), languages.isEmpty() ? edition.languages() : languages,
                        first(archive(data.path("ocaid")), edition.archiveId()));
                if (description == null) {
                    var desc = data.path("description");
                    description = text(desc.isObject() ? desc.path("value") : desc);
                }
            } catch (CatalogFailure unavailable) {
                partial = true;
            }
        }
        var enriched = new Work(id, work.title(), work.authors(), work.year(), work.coverId(),
                work.editionCount(), work.languages(), edition, work.authorKeys(),
                subjects.isEmpty() ? work.subjects() : subjects);
        return new Details(enriched, description, subjects, partial);
    }

    private static String identifier(JsonNode field, String prefix, String suffix) {
        String raw = text(field);
        if (raw == null) return null;
        String value = raw.startsWith(prefix) ? raw.substring(prefix.length()) : raw;
        return value.matches("OL[0-9]{1,15}" + suffix) ? value : null;
    }

    private static Integer positive(JsonNode node) {
        return node.isIntegralNumber() && node.canConvertToInt() && node.asInt() > 0 ? node.asInt() : null;
    }

    private static String first(String preferred, String fallback) { return preferred == null ? fallback : preferred; }

    private static String text(JsonNode field) {
        if (field.isArray()) field = field.path(0);
        return field.isString() && !field.asString().isBlank() ? field.asString().strip() : null;
    }

    private static List<String> strings(JsonNode array) {
        if (!array.isArray()) return List.of();
        return java.util.stream.StreamSupport.stream(array.spliterator(), false).map(OpenLibraryProvider::text).filter(Objects::nonNull).distinct().toList();
    }

    private static List<String> languages(JsonNode array) {
        if (!array.isArray()) return List.of();
        return java.util.stream.StreamSupport.stream(array.spliterator(), false).map(n -> text(n.isObject() ? n.path("key") : n))
                .filter(Objects::nonNull).map(s -> s.replaceFirst("^/languages/", ""))
                .filter(s -> s.matches("[a-z]{3}")).distinct().toList();
    }

    private static String chooseIsbn(List<String> isbns, String requested) {
        if (!requested.isEmpty() && isbns.contains(requested)) return requested;
        return isbns.stream().filter(CatalogService::validIsbn)
                .max(java.util.Comparator.comparingInt(String::length)).orElse(null);
    }

    private static String archive(JsonNode node) {
        var id = text(node);
        return id != null && id.matches("[A-Za-z0-9_-]{1,100}") ? id : null;
    }
}
