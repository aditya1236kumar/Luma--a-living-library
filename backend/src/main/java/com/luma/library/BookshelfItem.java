package com.luma.library;

import com.luma.books.Book;
import com.luma.common.AuditedEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "bookshelf_items")
public class BookshelfItem extends AuditedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bookshelf_id", nullable = false, updatable = false)
    private Bookshelf bookshelf;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false, updatable = false)
    private Book book;

    protected BookshelfItem() {}

    public BookshelfItem(Bookshelf bookshelf, Book book) {
        this.bookshelf = bookshelf;
        this.book = book;
    }

    public Bookshelf getBookshelf() {
        return bookshelf;
    }

    public Book getBook() {
        return book;
    }

}
