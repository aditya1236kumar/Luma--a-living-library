package com.luma.books;

import com.luma.common.AuditedEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "book_categories")
public class BookCategory extends AuditedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false, updatable = false)
    private Book book;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false, updatable = false)
    private Category category;

    protected BookCategory() {}

    public BookCategory(Book book, Category category) {
        this.book = book;
        this.category = category;
    }

    public Book getBook() {
        return book;
    }

    public Category getCategory() {
        return category;
    }

}
