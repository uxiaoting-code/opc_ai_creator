package com.opc.server.ai.langchain;

import com.opc.server.dto.AiWorkflowPlan;
import com.opc.server.dto.AiWorkflowPlanRequest;
import com.opc.server.dto.AiWorkflowStepPlan;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 将用户的复合创作需求转换为受控、可依赖执行的工作流计划。 */
@Component
public class AiWorkflowPlanner {

    private static final Logger log = LoggerFactory.getLogger(AiWorkflowPlanner.class);
    private static final Pattern SECOND_PATTERN = Pattern.compile("(\\d+)\\s*秒");
    private static final Pattern TASK_NO_PATTERN = Pattern.compile("task_[A-Za-z0-9_-]+");
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "CREATE_IMAGE", "CREATE_VIDEO", "CREATE_AUDIO",
            "QUERY_WALLET", "QUERY_ORDER", "QUERY_TASK",
            "SELECT_RECENT_WORK");
    private static final String PLANNER_SYSTEM_PROMPT = """
            你是 OPC AI 创作平台的工作流规划器。
            只输出 JSON，不要输出 Markdown 或解释。
            允许的步骤类型只有 CREATE_IMAGE、CREATE_VIDEO、CREATE_AUDIO、
            QUERY_WALLET、QUERY_ORDER、QUERY_TASK、SELECT_RECENT_WORK。
            不要使用固定的“图片→钱包→视频”顺序；步骤顺序和依赖必须来自用户表达及真实数据依赖。
            用户说先/再/然后/最后时，用 dependsOn 尊重用户要求的先后顺序。
            用户说同时/一起/另外时，不要给相互独立步骤建立依赖。
            视频使用本流程刚生成的图片时，referenceFrom 指向图片步骤的 resultUrl。
            视频使用用户已有作品时，先输出 SELECT_RECENT_WORK，再让视频依赖它，
            referenceFrom 指向该步骤的 resourceUrl。
            用户指定模型时，在生成步骤填写 providerHint；指定风格或线路时填写 skillHint。
            providerHint 和 skillHint 只是语义提示，不要输出数据库 ID。
            不要输出 userId、订单 ID、密钥或任意代码。
            每个步骤必须有唯一 key，dependsOn 只能引用前面的步骤 key。
            输出格式：
            {"title":"标题","steps":[
              {"key":"wallet","type":"QUERY_WALLET","dependsOn":[]},
              {"key":"image","type":"CREATE_IMAGE","dependsOn":["wallet"],"prompt":"...","providerHint":"可灵","skillHint":"写实"},
              {"key":"video","type":"CREATE_VIDEO","dependsOn":["image"],"prompt":"...","durationSeconds":1,"referenceFrom":"image.resultUrl"}
            ]}
            """;

    private final ChatModelFactory chatModelFactory;
    private final ObjectMapper objectMapper;

    public AiWorkflowPlanner(ChatModelFactory chatModelFactory, ObjectMapper objectMapper) {
        this.chatModelFactory = chatModelFactory;
        this.objectMapper = objectMapper;
    }

    public AiWorkflowPlan plan(AiWorkflowPlanRequest request) {
        ResolvedChatModel resolved = chatModelFactory.resolve(request.chatProviderConfigId());
        if (resolved.mock()) {
            return heuristicPlan(request);
        }
        try {
            String referenceContext = request.referenceWorkId() == null
                    ? "未指定已有参考作品"
                    : "服务端已选中参考作品 ID=" + request.referenceWorkId();
            ChatResponse response = resolved.model().chat(List.of(
                    SystemMessage.from(PLANNER_SYSTEM_PROMPT),
                    UserMessage.from("用户需求：" + request.message()
                            + "\n参考作品：" + referenceContext)
            ));
            String raw = response.aiMessage() == null ? null : response.aiMessage().text();
            AiWorkflowPlan plan = objectMapper.readValue(stripCodeFence(raw), AiWorkflowPlan.class);
            return validateOrFallback(plan, request);
        } catch (Exception e) {
            log.warn("AI 工作流计划解析失败，使用确定性计划：{}", e.getMessage());
            return heuristicPlan(request);
        }
    }

    private AiWorkflowPlan validateOrFallback(AiWorkflowPlan plan, AiWorkflowPlanRequest request) {
        if (plan == null || plan.steps() == null || plan.steps().isEmpty()) {
            return heuristicPlan(request);
        }
        Map<String, AiWorkflowStepPlan> byKey = new HashMap<>();
        List<AiWorkflowStepPlan> steps = new ArrayList<>();
        int index = 0;
        for (AiWorkflowStepPlan step : plan.steps()) {
            if (step == null || step.type() == null) continue;
            String type = step.type().toUpperCase(Locale.ROOT);
            if (!ALLOWED_TYPES.contains(type)) continue;
            String key = step.key();
            if (key == null || key.isBlank() || byKey.containsKey(key)) {
                key = type.toLowerCase(Locale.ROOT) + "_" + (++index);
            }
            List<String> deps = step.dependsOn() == null ? List.of() : step.dependsOn();
            List<String> validDeps = deps.stream().filter(byKey::containsKey).distinct().toList();
            AiWorkflowStepPlan normalized = new AiWorkflowStepPlan(
                    key, type, validDeps, step.prompt(), step.negativePrompt(),
                    normalizeDuration(step.durationSeconds()), step.referenceFrom(),
                    step.taskNo(), step.taskFrom(), step.voiceCode(), step.language(),
                    step.speed(), step.format(), step.providerHint(), step.skillHint(),
                    step.workId(), step.workType(), step.keyword()
            );
            byKey.put(key, normalized);
            steps.add(normalized);
        }
        if (steps.isEmpty()) return heuristicPlan(request);
        return preferReferenceWorkVideo(ensureReferenceWork(new AiWorkflowPlan(
                plan.title() == null || plan.title().isBlank() ? "AI 创作工作流" : plan.title(),
                steps
        ), request), request);
    }

    private AiWorkflowPlan heuristicPlan(AiWorkflowPlanRequest request) {
        String message = request.message().trim();
        String lower = message.toLowerCase(Locale.ROOT);
        boolean parallel = containsAny(lower, "同时", "一起", "并行", "另外");
        boolean wantsWallet = containsAny(lower, "钱包", "余额", "算力", "收入", "提现");
        boolean wantsOrder = containsAny(lower, "当前订单", "订单要求", "接单", "订单详情",
                "最近商单", "最近订单", "商单要求");
        boolean wantsImage = containsAny(lower, "图片", "主图", "海报", "图像", "画");
        boolean wantsVideo = containsAny(lower, "视频", "动图", "动画");
        boolean wantsAudio = containsAny(lower, "音频", "配音", "语音", "tts");
        Matcher taskMatcher = TASK_NO_PATTERN.matcher(message);
        boolean wantsTask = taskMatcher.find();
        String taskNo = wantsTask ? taskMatcher.group() : null;

        List<Candidate> candidates = new ArrayList<>();
        add(candidates, "wallet", "QUERY_WALLET", lower, "钱包", "余额", "算力", "收入", "提现");
        add(candidates, "order", "QUERY_ORDER", lower, "当前订单", "订单要求", "接单",
                "订单详情", "订单", "最近商单", "商单要求");
        if (wantsTask) candidates.add(new Candidate("task", "QUERY_TASK", position(lower, "任务状态", "任务进度", "task_"), null));
        add(candidates, "image", "CREATE_IMAGE", lower, "图片", "主图", "海报", "图像", "画");
        add(candidates, "video", "CREATE_VIDEO", lower, "视频", "动图", "动画");
        add(candidates, "audio", "CREATE_AUDIO", lower, "音频", "配音", "语音", "tts");
        candidates.sort(Comparator.comparingInt(Candidate::position));

        boolean hasImage = candidates.stream().anyMatch(c -> c.type().equals("CREATE_IMAGE"));
        boolean hasVideo = candidates.stream().anyMatch(c -> c.type().equals("CREATE_VIDEO"));
        if (hasVideo && !hasImage && request.referenceWorkId() == null) {
            candidates.add(new Candidate("image", "CREATE_IMAGE", Integer.MIN_VALUE, null));
            candidates.sort(Comparator.comparingInt(Candidate::position));
            hasImage = true;
        }
        if (candidates.isEmpty()) {
            candidates.add(new Candidate("image", "CREATE_IMAGE", 0, null));
        }

        List<AiWorkflowStepPlan> steps = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        String previousKey = null;
        String imageKey = hasImage ? "image" : null;
        for (Candidate candidate : candidates) {
            String key = candidate.key();
            int suffix = 2;
            while (!keys.add(key)) key = candidate.key() + "_" + suffix++;
            List<String> deps = new ArrayList<>();
            if (!parallel && previousKey != null) deps.add(previousKey);
            if (candidate.type().equals("CREATE_VIDEO") && imageKey != null && !key.equals(imageKey)) {
                if (!deps.contains(imageKey)) deps.add(imageKey);
            }
            String reference = candidate.type().equals("CREATE_VIDEO") && imageKey != null
                    ? imageKey + ".resultUrl" : null;
            String prompt = switch (candidate.type()) {
                case "CREATE_IMAGE", "CREATE_VIDEO", "CREATE_AUDIO" -> message;
                default -> null;
            };
            String providerHint = providerHint(message, candidate.type());
            String skillHint = skillHint(message, candidate.type());
            String negative = candidate.type().equals("CREATE_AUDIO") ? null
                    : (candidate.type().startsWith("CREATE_") ? "低清晰度，水印，错误文字，侵犯版权" : null);
            Integer duration = candidate.type().equals("CREATE_VIDEO")
                    ? duration(message, request.durationSeconds()) : null;
            steps.add(new AiWorkflowStepPlan(
                    key, candidate.type(), deps, prompt, negative, duration, reference,
                    candidate.type().equals("QUERY_TASK") ? taskNo : null,
                    null,
                    candidate.type().equals("CREATE_AUDIO") ? "warm_female" : null,
                    candidate.type().equals("CREATE_AUDIO") ? "zh-CN" : null,
                    candidate.type().equals("CREATE_AUDIO") ? 1.0 : null,
                    candidate.type().equals("CREATE_AUDIO") ? "MP3" : null,
                    providerHint, skillHint, null, null, null
            ));
            previousKey = key;
        }
        return preferReferenceWorkVideo(
                ensureReferenceWork(new AiWorkflowPlan("AI 创作工作流", steps), request),
                request);
    }

    private AiWorkflowPlan ensureReferenceWork(AiWorkflowPlan plan,
                                               AiWorkflowPlanRequest request) {
        Long workId = request.referenceWorkId();
        if (workId == null) return plan;

        List<AiWorkflowStepPlan> steps = new ArrayList<>(plan.steps());
        int videoIndex = -1;
        for (int i = 0; i < steps.size(); i++) {
            if ("CREATE_VIDEO".equalsIgnoreCase(steps.get(i).type())) {
                videoIndex = i;
                break;
            }
        }
        if (videoIndex < 0) return plan;

        String referenceKey = null;
        for (AiWorkflowStepPlan step : steps) {
            if ("SELECT_RECENT_WORK".equalsIgnoreCase(step.type())) {
                referenceKey = step.key();
                break;
            }
        }
        if (referenceKey == null) {
            Set<String> keys = new HashSet<>();
            steps.forEach(step -> keys.add(step.key()));
            referenceKey = "reference_work";
            int suffix = 2;
            while (keys.contains(referenceKey)) {
                referenceKey = "reference_work_" + suffix++;
            }
            steps.add(videoIndex, new AiWorkflowStepPlan(
                    referenceKey, "SELECT_RECENT_WORK", List.of(), null, null,
                    null, null, null, null, null, null, null, null,
                    null, null, workId, "IMAGE", null));
        } else {
            for (int i = 0; i < steps.size(); i++) {
                AiWorkflowStepPlan step = steps.get(i);
                if (step.key().equals(referenceKey)) {
                    steps.set(i, withReferenceWork(step, workId));
                }
            }
        }

        String finalReferenceKey = referenceKey;
        for (int i = 0; i < steps.size(); i++) {
            AiWorkflowStepPlan step = steps.get(i);
            if (!"CREATE_VIDEO".equalsIgnoreCase(step.type())) continue;
            List<String> deps = new ArrayList<>(
                    step.dependsOn() == null ? List.of() : step.dependsOn());
            if (!deps.contains(finalReferenceKey)) deps.add(finalReferenceKey);
            steps.set(i, new AiWorkflowStepPlan(
                    step.key(), step.type(), deps, step.prompt(), step.negativePrompt(),
                    step.durationSeconds(), finalReferenceKey + ".resourceUrl",
                    step.taskNo(), step.taskFrom(), step.voiceCode(), step.language(),
                    step.speed(), step.format(), step.providerHint(), step.skillHint(),
                    step.workId(), step.workType(), step.keyword()
            ));
        }
        return new AiWorkflowPlan(plan.title(), steps);
    }

    private AiWorkflowStepPlan withReferenceWork(AiWorkflowStepPlan step, Long workId) {
        return new AiWorkflowStepPlan(
                step.key(), step.type(), step.dependsOn(), step.prompt(),
                step.negativePrompt(), step.durationSeconds(), step.referenceFrom(),
                step.taskNo(), step.taskFrom(), step.voiceCode(), step.language(),
                step.speed(), step.format(), step.providerHint(), step.skillHint(),
                workId, "IMAGE", step.keyword()
        );
    }

    /**
     * 用户明确表示“基于这个/刚才那张”生成视频时，以已选中的最近作品为唯一视频参考，
     * 移除模型误加的“重新生成底图”步骤，避免无意义地再出一张图片。
     */
    private AiWorkflowPlan preferReferenceWorkVideo(AiWorkflowPlan plan,
                                                    AiWorkflowPlanRequest request) {
        if (request.referenceWorkId() == null || plan == null || plan.steps() == null) {
            return plan;
        }
        String lower = request.message() == null
                ? "" : request.message().toLowerCase(Locale.ROOT);
        boolean usesExisting = containsAny(lower, "基于这个", "基于它", "基于刚才",
                "刚才", "刚刚", "上一条", "上一个作品", "上面这张", "上面的图",
                "这个结果", "这张结果", "用这个", "用这张", "用刚才",
                "把这张", "把这个", "根据这个", "根据这张", "按照这个",
                "按照这张", "照着这个");
        boolean asksNewImage = containsAny(lower, "重新生成", "新图", "再做一张",
                "先生成一张", "另外生成", "换一张", "新的图片", "再加一张",
                "生成一张图片", "生成一张图", "做一张图", "先做一张");
        if (!usesExisting || asksNewImage) {
            return plan;
        }

        Set<String> imageKeys = new HashSet<>();
        boolean hasVideo = false;
        for (AiWorkflowStepPlan step : plan.steps()) {
            if ("CREATE_IMAGE".equalsIgnoreCase(step.type()) && step.key() != null) {
                imageKeys.add(step.key());
            }
            if ("CREATE_VIDEO".equalsIgnoreCase(step.type())) {
                hasVideo = true;
            }
        }
        if (!hasVideo || imageKeys.isEmpty()) {
            return plan;
        }

        boolean imageNeededElsewhere = plan.steps().stream()
                .filter(step -> !"CREATE_IMAGE".equalsIgnoreCase(step.type()))
                .filter(step -> !"CREATE_VIDEO".equalsIgnoreCase(step.type()))
                .anyMatch(step -> (step.dependsOn() != null
                        && step.dependsOn().stream().anyMatch(imageKeys::contains))
                        || (step.taskFrom() != null && imageKeys.contains(step.taskFrom())));
        if (imageNeededElsewhere) {
            return plan;
        }

        List<AiWorkflowStepPlan> filtered = new ArrayList<>();
        for (AiWorkflowStepPlan step : plan.steps()) {
            if ("CREATE_IMAGE".equalsIgnoreCase(step.type())) {
                continue;
            }
            List<String> deps = step.dependsOn() == null
                    ? List.of()
                    : step.dependsOn().stream()
                    .filter(dep -> !imageKeys.contains(dep))
                    .toList();
            filtered.add(new AiWorkflowStepPlan(
                    step.key(), step.type(), deps, step.prompt(), step.negativePrompt(),
                    step.durationSeconds(), step.referenceFrom(), step.taskNo(),
                    step.taskFrom(), step.voiceCode(), step.language(), step.speed(),
                    step.format(), step.providerHint(), step.skillHint(), step.workId(),
                    step.workType(), step.keyword()));
        }
        return new AiWorkflowPlan(plan.title(), filtered);
    }

    private String providerHint(String message, String type) {
        String lower = message.toLowerCase(Locale.ROOT);
        if ("CREATE_VIDEO".equals(type)) {
            if (containsAny(lower, "可灵", "kling", "阿里云视频")) return "kling";
            if (containsAny(lower, "火山", "即梦", "volcengine")) return "volcengine";
        }
        if ("CREATE_AUDIO".equals(type)) {
            if (containsAny(lower, "cosy", "cosyvoice", "阿里云配音")) return "cosyvoice";
            if (containsAny(lower, "火山配音", "豆包语音", "volcengine tts")) return "volcengine-tts";
        }
        if ("CREATE_IMAGE".equals(type)) {
            if (containsAny(lower, "stable diffusion", "sd webui", "comfyui")) {
                return "stable-diffusion";
            }
            if (containsAny(lower, "即梦图片", "字节图片", "tt image")) return "tt-image";
        }
        if (containsAny(lower, "mock", "模拟模型")) return "mock";
        return null;
    }

    private String skillHint(String message, String type) {
        String lower = message.toLowerCase(Locale.ROOT);
        if (!type.startsWith("CREATE_")) return null;
        if (containsAny(lower, "写实", "摄影", "商品图", "商业摄影")) return "写实";
        if (containsAny(lower, "二次元", "动漫", "卡通", "插画")) return "二次元";
        if (containsAny(lower, "电影感", "电影", "叙事")) return "电影";
        if ("CREATE_AUDIO".equals(type) && containsAny(lower, "温柔", "女声")) {
            return "温柔";
        }
        return null;
    }

    private static void add(List<Candidate> candidates, String key, String type,
                            String text, String... keywords) {
        int pos = position(text, keywords);
        if (pos != Integer.MAX_VALUE) candidates.add(new Candidate(key, type, pos, null));
    }

    private static int position(String text, String... keywords) {
        int result = Integer.MAX_VALUE;
        for (String keyword : keywords) {
            int pos = text.indexOf(keyword.toLowerCase(Locale.ROOT));
            if (pos >= 0) result = Math.min(result, pos);
        }
        return result;
    }

    private int duration(String message, Integer override) {
        if (override != null) return normalizeDuration(override);
        Matcher matcher = SECOND_PATTERN.matcher(message);
        if (matcher.find()) {
            try {
                return normalizeDuration(Integer.parseInt(matcher.group(1)));
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return 5;
    }

    private Integer normalizeDuration(Integer duration) {
        return duration == null ? null : Math.max(1, Math.min(10, duration));
    }

    private static boolean containsAny(String text, String... values) {
        return position(text, values) != Integer.MAX_VALUE;
    }

    private static String stripCodeFence(String text) {
        if (text == null) return "";
        String value = text.trim();
        if (value.startsWith("```")) {
            int firstLine = value.indexOf('\n');
            if (firstLine >= 0) value = value.substring(firstLine + 1);
            if (value.endsWith("```")) value = value.substring(0, value.length() - 3);
        }
        return value.trim();
    }

    private record Candidate(String key, String type, int position, String taskNo) {
    }
}
