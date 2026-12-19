package com.luma.documents;

import com.luma.common.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "document_chunks")
public class DocumentChunk extends AuditedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false, updatable = false)
    private Document document;

    @Column(name = "ordinal", nullable = false)
    private int ordinal;

    @Column(name = "page_start", nullable = false)
    private int pageStart;

    @Column(name = "page_end", nullable = false)
    private int pageEnd;

    @Column(name = "content", nullable = false, columnDefinition = "text")
    private String content;

    protected DocumentChunk() {}

    public DocumentChunk(Document document, int ordinal, int pageStart, int pageEnd, String content) {
        this.document = document;
        this.ordinal = ordinal;
        this.pageStart = pageStart;
        this.pageEnd = pageEnd;
        this.content = content;
    }

    public Document getDocument() {
        return document;
    }

    public int getOrdinal() {
        return ordinal;
    }

    public int getPageStart() {
        return pageStart;
    }

    public int getPageEnd() {
        return pageEnd;
    }

    public String getContent() {
        return content;
    }

}
