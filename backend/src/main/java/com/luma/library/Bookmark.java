package com.luma.library;

import com.luma.books.BookEdition;
import com.luma.common.AuditedEntity;
import com.luma.users.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "bookmarks")
public class Bookmark extends AuditedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "edition_id", updatable = false)
    private BookEdition edition;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "book_id", updatable = false)
    private com.luma.books.Book book;

    public com.luma.books.Book getBook() {
        return book == null ? edition.getBook() : book;
    }

    @Column(name = "page_number", nullable = false)
    private int pageNumber;

    protected Bookmark() {}

    public Bookmark(User user, BookEdition edition, int pageNumber) {
        this.user = user;
        this.edition = edition;
        this.pageNumber = pageNumber;
    }

    public User getUser() {
        return user;
    }

    public BookEdition getEdition() {
        return edition;
    }

    public int getPageNumber() {
        return pageNumber;
    }

}
