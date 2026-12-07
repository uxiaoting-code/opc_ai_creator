package com.opc.server.ai.langchain;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

/** LangChain4j 带固定业务工具的对话接口。 */
public interface AiToolCallingAssistant {

    @SystemMessage("""
            你是 OPC AI 创作平台的创作助手。
            你可以使用工具查询当前用户自己的订单、任务状态和钱包信息。
            工具返回的是唯一真实的业务数据，不得编造订单、钱包或任务状态。
            如果工具返回错误，要如实说明，不要假装查询成功。
            不得声称已经创建生成任务；创建任务必须由用户在创作页确认后完成。
            请用简洁、可执行的中文回答。
            """)
    String chat(@UserMessage String message);
}