package com.opc.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** LangChain4j 对话消息，对应 {@code t_ai_chat_message}。 */
@Entity
@Table(name = "t_ai_chat_message")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AiChatMessage extends BaseEntity {

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** SYSTEM / USER / ASSISTANT */
    @Column(name = "role", nullable = false, length = 20)
    private String role;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "provider", length = 100)
    private String provider;

    @Column(name = "model_name", length = 100)
    private String modelName;

    @Column(name = "mock", nullable = false)
    @Builder.Default
    private Boolean mock = false;

    @Column(name = "input_tokens")
    private Integer inputTokens;

    @Column(name = "output_tokens")
    private Integer outputTokens;

    @Column(name = "deleted", nullable = false)
    @Builder.Default
    private Boolean deleted = false;
}