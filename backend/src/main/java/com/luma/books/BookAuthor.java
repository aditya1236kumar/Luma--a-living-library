package com.luma.books;

import com.luma.common.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "book_authors")
public class BookAuthor extends AuditedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false, updatable = false)
    private Book book;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id", nullable = false, updatable = false)
    private Author author;

    @Column(name = "credit_order", nullable = false)
    private int creditOrder;

    protected BookAuthor() {}

    public BookAuthor(Book book, Author author, int creditOrder) {
        this.book = book;
        this.author = author;
        this.creditOrder = creditOrder;
    }

    public Book getBook() {
        return book;
    }

    public Author getAuthor() {
        return author;
    }

    public int getCreditOrder() {
        return creditOrder;
    }

}
