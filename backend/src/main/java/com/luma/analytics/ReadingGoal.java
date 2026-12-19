package com.luma.analytics;

import com.luma.common.AuditedEntity;
import com.luma.users.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "reading_goals")
public class ReadingGoal extends AuditedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "goal_year", nullable = false)
    private int goalYear;

    @Column(name = "target_books", nullable = false)
    private int targetBooks;

    protected ReadingGoal() {}

    public ReadingGoal(User user, int goalYear, int targetBooks) {
        this.user = user;
        this.goalYear = goalYear;
        this.targetBooks = targetBooks;
    }

    public User getUser() {
        return user;
    }

    public int getGoalYear() {
        return goalYear;
    }

    public int getTargetBooks() {
        return targetBooks;
    }

    public void changeTarget(int targetBooks) {
        this.targetBooks = targetBooks;
    }
}
