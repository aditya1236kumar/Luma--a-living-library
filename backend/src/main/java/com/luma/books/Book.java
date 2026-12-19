package com.luma.books;

import com.luma.common.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "books")
public class Book extends AuditedEntity {
    @Column(name = "title", nullable = false, length = 500)
    private String title;

    @Column(name = "first_published_year")
    private Integer firstPublishedYear;

    @Column(name = "provider", length = 64)
    private String provider;

    @Column(name = "external_id", length = 255)
    private String externalId;

    protected Book() {}

    public Book(String title, Integer firstPublishedYear, String provider, String externalId) {
        this.title = title;
        this.firstPublishedYear = firstPublishedYear;
        this.provider = provider;
        this.externalId = externalId;
    }

    public String getTitle() {
        return title;
    }

    public Integer getFirstPublishedYear() {
        return firstPublishedYear;
    }

    public String getProvider() {
        return provider;
    }

    public String getExternalId() {
        return externalId;
    }

}
