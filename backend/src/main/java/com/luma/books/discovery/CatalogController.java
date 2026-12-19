package com.luma.books.discovery;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.luma.books.discovery.BookProvider.*;
import static com.luma.books.discovery.CatalogService.*;

@RestController
@RequestMapping("/api/v1")
class CatalogController {
    private final CatalogService catalog;

    CatalogController(CatalogService catalog) { this.catalog = catalog; }

    @GetMapping("/books")
    Response<Page> search(@RequestParam(defaultValue="") String q,
                          @RequestParam(defaultValue="all") String field,
                          @RequestParam(defaultValue="") String genre,
                          @RequestParam(required=false) Integer year,
                          @RequestParam(defaultValue="") String language,
                          @RequestParam(defaultValue="relevance") String sort,
                          @RequestParam(defaultValue="1") int page,
                          @RequestParam(defaultValue="12") int limit) {
        return catalog.search(new Query(q, field, genre, year, language, sort, page, limit));
    }

    @GetMapping("/suggestions")
    Response<Page> suggestions(@RequestParam String q, @RequestParam(defaultValue="all") String field,
                               @RequestParam(defaultValue="") String genre,
                               @RequestParam(required=false) Integer year,
                               @RequestParam(defaultValue="") String language) {
        if (q.strip().length() < 3) throw CatalogFailure.input("Enter at least three characters.");
        return catalog.search(new Query(q, field, genre, year, language, "relevance", 1, 5));
    }

    @GetMapping("/books/{id}")
    Response<Details> details(@PathVariable String id, @RequestParam(defaultValue="") String isbn) {
        return catalog.details(id, isbn);
    }
}
