package com.luma.books.discovery;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Service;

import static com.luma.books.discovery.BookProvider.*;

@Service
public class CatalogService {
    private final BookProvider provider;
    private final Cache<Query, Results> searches;
    private final Cache<Selection, Details> details;
    private final Cache<String, Work> known;

    CatalogService(BookProvider provider, CatalogOptions options) {
        this.provider = provider;
        searches = Caffeine.newBuilder().recordStats().maximumSize(256).expireAfterWrite(options.cacheTtl()).build();
        details = Caffeine.newBuilder().recordStats().maximumSize(512).expireAfterWrite(options.cacheTtl()).build();
        known = Caffeine.newBuilder().recordStats().maximumSize(1500).expireAfterWrite(options.cacheTtl()).build();
    }

    @org.springframework.beans.factory.annotation.Autowired
    void metrics(io.micrometer.core.instrument.MeterRegistry registry) {
        io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics.monitor(registry, searches, "catalog.search");
        io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics.monitor(registry, details, "catalog.details");
        io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics.monitor(registry, known, "catalog.works");
    }

    public record Response<T>(String provider, boolean cached, T data) {}
    record Selection(String id, String isbn) {}
    public record Page(List<Work> books, Long total, String totalRelation, int returned,
                       int page, int limit, boolean hasNext) {}

    Response<Page> search(Query raw) {
        var query = validate(raw);
        var result = load(searches, query, provider::search);
        var data = result.data();
        int returned = data.books().size();
        data.books().forEach(book -> known.put(book.id(), book));
        String relation = data.total() == null ? "unknown" : data.exact() ? "exact" : "estimated";
        boolean next = query.page() < 100 && (data.exact()
                ? data.total() > (long) query.page() * query.limit()
                : returned == query.limit());
        return new Response<>(provider.name(), result.cached(),
                new Page(data.books(), data.total(), relation, returned, query.page(), query.limit(), next));
    }

    Response<Details> details(String id, String isbn) {
        if (!provider.validId(id)) throw CatalogFailure.input("Invalid work identifier.");
        if (!isbn.isEmpty() && !validIsbn(isbn)) throw CatalogFailure.input("Invalid ISBN.");
        var key = new Selection(id, isbn);
        var result = load(details, key, k -> provider.details(k.id(), k.isbn()));
        if (result.data().partial()) details.invalidate(key);
        known.put(id, result.data().book());
        return result;
    }

    public Work resolve(String id) {
        var found = known.getIfPresent(id);
        return found == null ? details(id, "").data().book() : found;
    }

    private <K,V> Response<V> load(Cache<K,V> cache, K key, Function<K,V> loader) {
        var cached = new AtomicBoolean(true);
        V data = cache.get(key, k -> {
            cached.set(false);
            return loader.apply(k);
        });
        return new Response<>(provider.name(), cached.get(), data);
    }

    private Query validate(Query query) {
        String q = query.q().strip();
        String genre = query.genre().strip();
        String field = query.field();
        String language = query.language().toLowerCase(Locale.ROOT);
        if (q.length() > 120 || genre.length() > 80 || (q+genre).chars().anyMatch(Character::isISOControl)
                || !Set.of("all","title","subject","isbn","author").contains(field)
                || !Set.of("newest","oldest","relevance").contains(query.sort())
                || (!language.isEmpty() && !language.matches("[a-z]{3}"))
                || (query.year() != null && (query.year() < 1 || query.year() > 9999))
                || query.page() < 1 || query.page() > 100 || query.limit() < 1 || query.limit() > 24) {
            throw CatalogFailure.input("Check the search fields, filters and page number.");
        }
        if (q.isEmpty() && genre.isEmpty() && language.isEmpty() && query.year() == null) {
            throw CatalogFailure.input("Enter a search term or choose a filter.");
        }
        String number = q.replaceAll("[- ]", "").toUpperCase(Locale.ROOT);
        if ((field.equals("isbn") && !q.isEmpty()) || (field.equals("all") && validIsbn(number))) {
            if (!validIsbn(number)) throw CatalogFailure.input("Enter a valid ISBN-10 or ISBN-13.");
            q = number;
            field = "isbn";
        }
        return new Query(q, field, genre, query.year(), language, query.sort(), query.page(), query.limit());
    }

    static boolean validIsbn(String code) {
        if (!code.matches("(?:97[89][0-9]{10}|[0-9]{9}[0-9X])")) return false;
        int sum = 0;
        for (int i = 0; i < code.length(); i++) {
            int digit = code.charAt(i) == 'X' ? 10 : code.charAt(i) - '0';
            int weight = code.length() == 10 ? 10-i : (i % 2 == 0 ? 1 : 3);
            sum += digit * weight;
        }
        return sum % (code.length() == 10 ? 11 : 10) == 0;
    }
}
