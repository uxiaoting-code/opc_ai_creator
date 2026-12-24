package com.opc.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Agent Skill 的不可变版本快照。 */
@Entity
@Table(name = "t_ai_skill_version", indexes = {
        @Index(name = "idx_ai_skill_version_skill", columnList = "skill_id,version_no")
})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AiSkillVersion extends BaseEntity {

    @Column(name = "skill_id", nullable = false)
    private Long skillId;

    @Column(name = "version_no", nullable = false)
    private Integer versionNo;

    @Column(name = "instructions_md", columnDefinition = "TEXT", nullable = false)
    private String instructionsMd;

    /** 工具白名单、允许动作、Style 白名单、模型限制和输出 Schema。 */
    @Column(name = "manifest_json", columnDefinition = "TEXT", nullable = false)
    private String manifestJson;

    @Column(name = "change_note", length = 500)
    private String changeNote;

    @Column(name = "created_by", length = 50)
    private String createdBy;
}
