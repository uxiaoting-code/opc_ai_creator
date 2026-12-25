package com.opc.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 新 Agent Skill：一套可版本化的 AI 任务方法；与旧 t_skill 创作预设无关。 */
@Entity
@Table(name = "t_ai_skill_definition")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AiSkillDefinition extends BaseEntity {

    @Column(name = "code", nullable = false, length = 80, unique = true)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "category", nullable = false, length = 40)
    private String category;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "icon", length = 20)
    private String icon;

    /** DRAFT / PUBLISHED / OFFLINE */
    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "current_version", nullable = false)
    private Integer currentVersion;

    /** 当前线上版本；编辑创建新草稿时不变，发布时才切换。 */
    @Column(name = "published_version")
    private Integer publishedVersion;

    @Column(name = "created_by", length = 50)
    private String createdBy;
}
