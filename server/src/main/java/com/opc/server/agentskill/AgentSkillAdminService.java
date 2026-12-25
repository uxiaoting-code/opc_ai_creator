package com.opc.server.agentskill;

import com.opc.server.common.BizException;
import com.opc.server.common.ErrorCode;
import com.opc.server.dto.AgentSkillAdminRequest;
import com.opc.server.dto.AgentSkillAdminResponse;
import com.opc.server.entity.AiSkillDefinition;
import com.opc.server.entity.AiSkillVersion;
import com.opc.server.repository.AiSkillDefinitionRepository;
import com.opc.server.repository.AiSkillVersionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

/** 管理端 Agent Skill 草稿、版本和发布。 */
@Service
public class AgentSkillAdminService {

    private final AiSkillDefinitionRepository definitionRepository;
    private final AiSkillVersionRepository versionRepository;
    private final ObjectMapper objectMapper;

    public AgentSkillAdminService(AiSkillDefinitionRepository definitionRepository,
                                  AiSkillVersionRepository versionRepository,
                                  ObjectMapper objectMapper) {
        this.definitionRepository = definitionRepository;
        this.versionRepository = versionRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<AgentSkillAdminResponse> list() {
        return definitionRepository.findAllByOrderByIdAsc().stream()
                .map(this::response).toList();
    }

    @Transactional
    public AgentSkillAdminResponse create(AgentSkillAdminRequest request) {
        String code = request.code().trim().toLowerCase();
        if (definitionRepository.findByCode(code).isPresent()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "Agent Skill code 已存在");
        }
        validateManifest(request.manifest());
        AiSkillDefinition definition = definitionRepository.save(AiSkillDefinition.builder()
                .code(code).name(request.name().trim())
                .category(request.category().trim().toUpperCase())
                .description(trimToNull(request.description()))
                .icon(trimToNull(request.icon())).status("DRAFT")
                .currentVersion(1).publishedVersion(null).createdBy("admin").build());
        saveVersion(definition.getId(), 1, request);
        return response(definition);
    }

    @Transactional
    public AgentSkillAdminResponse update(Long id, AgentSkillAdminRequest request) {
        AiSkillDefinition definition = load(id);
        validateManifest(request.manifest());
        int next = definition.getCurrentVersion() + 1;
        definition.setName(request.name().trim());
        definition.setCategory(request.category().trim().toUpperCase());
        definition.setDescription(trimToNull(request.description()));
        definition.setIcon(trimToNull(request.icon()));
        definition.setCurrentVersion(next);
        definition.setStatus(definition.getPublishedVersion() == null ? "DRAFT" : "PUBLISHED");
        definitionRepository.save(definition);
        saveVersion(definition.getId(), next, request);
        return response(definition);
    }

    @Transactional
    public AgentSkillAdminResponse publish(Long id) {
        AiSkillDefinition definition = load(id);
        definition.setPublishedVersion(definition.getCurrentVersion());
        definition.setStatus("PUBLISHED");
        return response(definitionRepository.save(definition));
    }

    @Transactional
    public AgentSkillAdminResponse offline(Long id) {
        AiSkillDefinition definition = load(id);
        definition.setStatus("OFFLINE");
        return response(definitionRepository.save(definition));
    }

    private void saveVersion(Long skillId, int versionNo, AgentSkillAdminRequest request) {
        versionRepository.save(AiSkillVersion.builder()
                .skillId(skillId).versionNo(versionNo)
                .instructionsMd(request.instructionsMd().trim())
                .manifestJson(request.manifest().toString())
                .changeNote(trimToNull(request.changeNote()))
                .createdBy("admin").build());
    }

    private AgentSkillAdminResponse response(AiSkillDefinition definition) {
        AiSkillVersion version = versionRepository
                .findBySkillIdAndVersionNo(definition.getId(), definition.getCurrentVersion())
                .orElse(null);
        return new AgentSkillAdminResponse(
                definition.getId(), definition.getCode(), definition.getName(),
                definition.getCategory(), definition.getDescription(), definition.getIcon(),
                definition.getStatus(), definition.getCurrentVersion(),
                definition.getPublishedVersion(),
                version == null ? null : version.getInstructionsMd(),
                version == null ? null : version.getManifestJson(),
                version == null ? null : version.getChangeNote(),
                definition.getUpdatedAt());
    }

    private AiSkillDefinition load(Long id) {
        return definitionRepository.findById(id)
                .orElseThrow(() -> new BizException(ErrorCode.BAD_REQUEST, "Agent Skill 不存在"));
    }

    private static void validateManifest(tools.jackson.databind.JsonNode manifest) {
        if (manifest == null || !manifest.isObject()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "manifest 必须是 JSON 对象");
        }
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String v = value.trim();
        return v.isEmpty() ? null : v;
    }
}
