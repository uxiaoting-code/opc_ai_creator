package com.opc.server.service;

import com.opc.server.common.BizException;
import com.opc.server.common.ErrorCode;
import com.opc.server.dto.AdminStyleRequest;
import com.opc.server.dto.AdminStyleResponse;
import com.opc.server.entity.Skill;
import com.opc.server.entity.enums.SkillType;
import com.opc.server.repository.SkillRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;

/** 管理端旧 t_skill 创作风格 CRUD；不改变其表结构和用户端语义。 */
@Service
public class AdminStyleService {

    private final SkillRepository repository;
    private final ObjectMapper objectMapper;

    public AdminStyleService(SkillRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<AdminStyleResponse> list() {
        return repository.findAll().stream()
                .sorted((a, b) -> {
                    int sort = Integer.compare(nz(a.getSortOrder()), nz(b.getSortOrder()));
                    return sort != 0 ? sort : Long.compare(nz(a.getId()), nz(b.getId()));
                })
                .map(AdminStyleResponse::from).toList();
    }

    @Transactional
    public AdminStyleResponse create(AdminStyleRequest request) {
        String code = request.code().trim();
        if (repository.existsByCode(code)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "风格编码已存在");
        }
        Skill style = new Skill();
        apply(style, request, code);
        style.setUsageCount(0);
        style.setFavoriteCount(0);
        style.setStatus(0);
        return AdminStyleResponse.from(repository.save(style));
    }

    @Transactional
    public AdminStyleResponse update(Long id, AdminStyleRequest request) {
        Skill style = load(id);
        String code = request.code().trim();
        repository.findByCode(code).filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw new BizException(ErrorCode.BAD_REQUEST, "风格编码已存在");
                });
        apply(style, request, code);
        return AdminStyleResponse.from(repository.save(style));
    }

    @Transactional
    public AdminStyleResponse publish(Long id) {
        Skill style = load(id);
        style.setStatus(1);
        return AdminStyleResponse.from(repository.save(style));
    }

    @Transactional
    public AdminStyleResponse offline(Long id) {
        Skill style = load(id);
        style.setStatus(0);
        return AdminStyleResponse.from(repository.save(style));
    }

    @Transactional
    public AdminStyleResponse cloneStyle(Long id) {
        Skill source = load(id);
        String base = source.getCode() + "-copy";
        String code = base;
        int i = 2;
        while (repository.existsByCode(code)) code = base + i++;
        Skill copy = Skill.builder()
                .code(code).name(source.getName() + " 副本").type(source.getType())
                .coverUrl(source.getCoverUrl()).description(source.getDescription())
                .scene(source.getScene()).provider(source.getProvider())
                .modelName(source.getModelName()).sampler(source.getSampler())
                .steps(source.getSteps()).cfgScale(source.getCfgScale())
                .width(source.getWidth()).height(source.getHeight())
                .promptPrefix(source.getPromptPrefix()).promptSuffix(source.getPromptSuffix())
                .negativePrompt(source.getNegativePrompt()).paramsJson(source.getParamsJson())
                .sortOrder(source.getSortOrder()).status(0)
                .usageCount(0).favoriteCount(0).build();
        return AdminStyleResponse.from(repository.save(copy));
    }

    private void apply(Skill style, AdminStyleRequest request, String code) {
        SkillType type;
        try {
            type = SkillType.valueOf(request.type().trim().toUpperCase());
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "type 必须是 TEXT_TO_IMAGE / IMAGE_TO_VIDEO / TEXT_TO_AUDIO");
        }
        if (request.steps() < 0 || request.width() < 0 || request.height() < 0
                || request.cfgScale().compareTo(BigDecimal.ZERO) < 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "生成参数不能为负数");
        }
        if (request.paramsJson() != null && !request.paramsJson().isBlank()) {
            try {
                JsonNode node = objectMapper.readTree(request.paramsJson());
                if (!node.isObject()) throw new IllegalArgumentException();
            } catch (Exception e) {
                throw new BizException(ErrorCode.BAD_REQUEST, "paramsJson 必须是 JSON 对象");
            }
        }
        style.setCode(code);
        style.setName(request.name().trim());
        style.setType(type);
        style.setCoverUrl(trimToNull(request.coverUrl()));
        style.setDescription(trimToNull(request.description()));
        style.setScene(trimToNull(request.scene()));
        style.setProvider(defaultIfBlank(request.provider(), "mock"));
        style.setModelName(trimToNull(request.modelName()));
        style.setSampler(trimToNull(request.sampler()));
        style.setSteps(request.steps());
        style.setCfgScale(request.cfgScale());
        style.setWidth(request.width());
        style.setHeight(request.height());
        style.setPromptPrefix(trimToNull(request.promptPrefix()));
        style.setPromptSuffix(trimToNull(request.promptSuffix()));
        style.setNegativePrompt(trimToNull(request.negativePrompt()));
        style.setParamsJson(trimToNull(request.paramsJson()));
        style.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
    }

    private Skill load(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new BizException(ErrorCode.SKILL_NOT_FOUND));
    }

    private static int nz(Integer value) { return value == null ? 0 : value; }
    private static long nz(Long value) { return value == null ? 0 : value; }
    private static String trimToNull(String value) {
        if (value == null) return null;
        String v = value.trim();
        return v.isEmpty() ? null : v;
    }
    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
