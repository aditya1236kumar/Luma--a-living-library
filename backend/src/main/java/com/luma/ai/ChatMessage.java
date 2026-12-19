package com.luma.ai;

import com.luma.common.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "chat_messages")
public class ChatMessage extends AuditedEntity {
    public enum Speaker { USER, ASSISTANT }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false, updatable = false)
    private ChatConversation conversation;

    @Column(name = "ordinal", nullable = false)
    private int ordinal;

    @Enumerated(EnumType.STRING)
    @Column(name = "speaker", nullable = false, length = 20)
    private Speaker speaker;

    @Column(name = "content", nullable = false, columnDefinition = "text")
    private String content;

    protected ChatMessage() {}

    public ChatMessage(ChatConversation conversation, int ordinal, Speaker speaker, String content) {
        this.conversation = conversation;
        this.ordinal = ordinal;
        this.speaker = speaker;
        this.content = content;
    }

    public ChatConversation getConversation() {
        return conversation;
    }

    public int getOrdinal() {
        return ordinal;
    }

    public Speaker getSpeaker() {
        return speaker;
    }

    public String getContent() {
        return content;
    }

}
