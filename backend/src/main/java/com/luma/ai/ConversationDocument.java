package com.luma.ai;

import com.luma.common.AuditedEntity;
import com.luma.documents.Document;
import com.luma.users.User;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "conversation_documents")
public class ConversationDocument extends AuditedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false, updatable = false)
    private ChatConversation conversation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false, updatable = false)
    private Document document;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    protected ConversationDocument() {}

    public ConversationDocument(ChatConversation conversation, Document document, User user) {
        this.conversation = conversation;
        this.document = document;
        this.user = user;
    }

    public ChatConversation getConversation() {
        return conversation;
    }

    public Document getDocument() {
        return document;
    }

    public User getUser() {
        return user;
    }

}
