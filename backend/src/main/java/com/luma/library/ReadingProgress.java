package com.luma.library;

import com.luma.books.Book;
import com.luma.common.AuditedEntity;
import com.luma.users.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "reading_progress")
public class ReadingProgress extends AuditedEntity {
    public enum Status { TO_READ, READING, FINISHED, ON_HOLD, DROPPED }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false, updatable = false)
    private Book book;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status;

    @Column(name = "percent", nullable = false)
    private int percent;

    private Integer currentPage;
    private Integer totalPages;
    private java.time.LocalDate startedOn;
    private java.time.LocalDate completedOn;

    protected ReadingProgress() {}

    public ReadingProgress(User user, Book book, Status status, int percent) {
        this.user = user;
        this.book = book;
        moveTo(status, percent);
    }

    public User getUser() {
        return user;
    }

    public Book getBook() {
        return book;
    }

    public Status getStatus() {
        return status;
    }

    public int getPercent() {
        return percent;
    }

    public void moveTo(Status status, int percent) {
        if (status == null || percent < 0 || percent > 100
                || (status == Status.TO_READ && percent != 0)
                || (status == Status.FINISHED) != (percent == 100)) {
            throw new IllegalArgumentException("Progress does not match reading status");
        }
        if (this.percent != percent || status == Status.TO_READ) {
            currentPage = null;
            totalPages = null;
        }
        if (status == Status.TO_READ) startedOn = null;
        if (status != Status.FINISHED) completedOn = null;
        this.status = status;
        this.percent = percent;
    }
}
