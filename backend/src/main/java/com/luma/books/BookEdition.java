package com.luma.books;

import com.luma.common.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "book_editions")
public class BookEdition extends AuditedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false, updatable = false)
    private Book book;

    @Column(name = "isbn", nullable = false, length = 13)
    private String isbn;

    protected BookEdition() {}

    public BookEdition(Book book, String isbn) {
        this.book = book;
        this.isbn = isbn;
    }

    public Book getBook() {
        return book;
    }

    public String getIsbn() {
        return isbn;
    }

}
