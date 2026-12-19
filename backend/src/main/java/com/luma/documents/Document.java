package com.luma.documents;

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
@Table(name = "documents")
public class Document extends AuditedEntity {
    public enum RightsBasis { OWNED, LICENSED, PUBLIC_DOMAIN }
    public enum Status { UPLOADING, PENDING, PROCESSING, READY, FAILED, OCR_REQUIRED }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "display_name", nullable = false, length = 255)
    private String displayName;

    @Column(name = "storage_key", nullable = false, length = 512)
    private String storageKey;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Enumerated(EnumType.STRING)
    @Column(name = "rights_basis", nullable = false, length = 32)
    private RightsBasis rightsBasis;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status;

    protected Document() {}

    public Document(
            User user,
            String displayName,
            String storageKey,
            long sizeBytes,
            RightsBasis rightsBasis,
            Status status) {
        this.user = user;
        this.displayName = displayName;
        this.storageKey = storageKey;
        this.sizeBytes = sizeBytes;
        this.rightsBasis = rightsBasis;
        this.status = status;
    }

    public User getUser() {
        return user;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public RightsBasis getRightsBasis() {
        return rightsBasis;
    }

    public Status getStatus() {
        return status;
    }

    public void changeStatus(Status status) {
        this.status = status;
    }
}
