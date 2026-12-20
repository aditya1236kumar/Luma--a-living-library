package com.luma.library;

import com.luma.common.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "reading_sessions")
public class ReadingSession extends AuditedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "progress_id", nullable = false, updatable = false)
    private ReadingProgress progress;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at", nullable = false)
    private Instant endedAt;

    @Column(name = "pages_read")
    private Integer pagesRead;

    public Integer getPagesRead() {
        return pagesRead;
    }

    protected ReadingSession() {}

    public ReadingSession(ReadingProgress progress, Instant startedAt, Instant endedAt) {
        this.progress = progress;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
    }

    public ReadingProgress getProgress() {
        return progress;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

}
