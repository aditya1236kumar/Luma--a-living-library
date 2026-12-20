package com.luma.books.discovery;

import java.util.List;

/** Provider-neutral, work-level navigation with edition-level publication data. */
public interface BookProvider {
    record Query(String q, String field, String genre, Integer year, String language, String sort,
                 int page, int limit) {}
    record Edition(String id, String title, String date, String publisher, String isbn,
                   Integer pages, List<String> languages, String archiveId) {}
    record Work(String id, String title, List<String> authors, Integer year, Integer coverId,
                Integer editionCount, List<String> languages, Edition edition, List<String> authorKeys, List<String> subjects) {}
    record Results(List<Work> books, Long total, boolean exact) {}
    record Details(Work book, String description, List<String> subjects, boolean partial) {}

    String name();
    boolean validId(String id);
    Results search(Query query);
    Details details(String id, String isbn);
}
