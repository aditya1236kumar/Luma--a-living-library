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
@Table(name = "ratings")
public class Rating extends AuditedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false, updatable = false)
    private Book book;

    @Column(name = "stars", nullable = false)
    private int stars;

    protected Rating() {}

    public Rating(User user, Book book, int stars) {
        this.user = user;
        this.book = book;
        this.stars = stars;
    }

    public User getUser() {
        return user;
    }

    public Book getBook() {
        return book;
    }

    public int getStars() {
        return stars;
    }

    public void revise(int stars) {
        this.stars = stars;
    }
}
