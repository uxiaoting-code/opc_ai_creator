package com.opc.server.ai.langchain;

import dev.langchain4j.service.UserMessage;

/** 自定义系统指令 + 动态工具白名单的 Agent Skill 对话接口。 */
public interface AgentSkillAssistant {
    String chat(@UserMessage String message);
}
