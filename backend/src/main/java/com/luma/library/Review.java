package com.luma.library;

import com.luma.books.Book;
import com.luma.common.AuditedEntity;
import com.luma.users.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "reviews")
public class Review extends AuditedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false, updatable = false)
    private Book book;

    @Column(name = "body", nullable = false, columnDefinition = "text")
    private String body;

    protected Review() {}

    public Review(User user, Book book, String body) {
        this.user = user;
        this.book = book;
        this.body = body;
    }

    public User getUser() {
        return user;
    }

    public Book getBook() {
        return book;
    }

    public String getBody() {
        return body;
    }

    public void revise(String body) {
        this.body = body;
    }
}
