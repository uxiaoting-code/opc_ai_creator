import '../../core/config/app_config.dart';
import '../../core/network/api_client.dart';
import '../../core/network/api_exception.dart';
import '../models/creator_ai.dart';
import '../models/creator_workflow.dart';

/// LangChain4j AI 编排接口。
class CreatorAiRepository {
  CreatorAiRepository(this._api);

  final ApiClient _api;

  Future<CreatorAiOptions> options() async {
    final data = await _api.get<Map<String, dynamic>>(
      ApiEndpoints.aiOptions,
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    if (data == null) {
      throw const ApiException(message: 'AI 配置目录为空');
    }
    return CreatorAiOptions.fromJson(data);
  }

  Future<CreatorAiAssistantResult> assistant({
    required String message,
    String? sessionNo,
    int? orderId,
    int? chatProviderConfigId,
    int? imageProviderConfigId,
    int? imageSkillId,
    int? videoProviderConfigId,
    int? videoSkillId,
    int? audioProviderConfigId,
    int? audioSkillId,
    int? referenceWorkId,
    int? referenceOrderId,
    int? durationSeconds,
  }) async {
    final data = await _api.post<Map<String, dynamic>>(
      ApiEndpoints.aiAssistant,
      body: {
        'message': message,
        'sessionNo': ?sessionNo,
        'orderId': ?orderId,
        'chatProviderConfigId': ?chatProviderConfigId,
        'imageProviderConfigId': ?imageProviderConfigId,
        'imageSkillId': ?imageSkillId,
        'videoProviderConfigId': ?videoProviderConfigId,
        'videoSkillId': ?videoSkillId,
        'audioProviderConfigId': ?audioProviderConfigId,
        'audioSkillId': ?audioSkillId,
        'referenceWorkId': ?referenceWorkId,
        'referenceOrderId': ?referenceOrderId,
        'durationSeconds': ?durationSeconds,
      },
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    if (data == null) {
      throw const ApiException(message: 'AI 助手没有返回结果');
    }
    return CreatorAiAssistantResult.fromJson(data);
  }

  Future<CreatorPromptOptimization> optimizePrompt({
    String? sessionNo,
    required String prompt,
    required String mediaType,
    int? orderId,
    int? providerConfigId,
  }) async {
    final data = await _api.post<Map<String, dynamic>>(
      ApiEndpoints.aiPromptOptimize,
      body: {
        'sessionNo': ?sessionNo,
        'prompt': prompt,
        'mediaType': mediaType,
        'orderId': ?orderId,
        'providerConfigId': ?providerConfigId,
      },
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    if (data == null) {
      throw const ApiException(message: 'AI 优化结果为空，请稍后重试');
    }
    return CreatorPromptOptimization.fromJson(data);
  }

  Future<CreatorAiChatReply> chat({
    required String message,
    String? sessionNo,
    int? orderId,
    int? providerConfigId,
  }) async {
    final data = await _api.post<Map<String, dynamic>>(
      ApiEndpoints.aiChat,
      body: {
        'message': message,
        'sessionNo': ?sessionNo,
        'orderId': ?orderId,
        'providerConfigId': ?providerConfigId,
      },
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    if (data == null) {
      throw const ApiException(message: 'AI 回复为空，请稍后重试');
    }
    return CreatorAiChatReply.fromJson(data);
  }

  Future<CreatorAiWorkflow> planWorkflow({
    required String message,
    String? sessionNo,
    int? orderId,
    int? chatProviderConfigId,
    int? imageProviderConfigId,
    int? imageSkillId,
    int? videoProviderConfigId,
    int? videoSkillId,
    int? audioProviderConfigId,
    int? audioSkillId,
    int? referenceWorkId,
    int? referenceOrderId,
    int? durationSeconds,
  }) async {
    final data = await _api.post<Map<String, dynamic>>(
      ApiEndpoints.aiWorkflowPlan,
      body: {
        'message': message,
        'sessionNo': ?sessionNo,
        'orderId': ?orderId,
        'chatProviderConfigId': ?chatProviderConfigId,
        'imageProviderConfigId': ?imageProviderConfigId,
        'imageSkillId': ?imageSkillId,
        'videoProviderConfigId': ?videoProviderConfigId,
        'videoSkillId': ?videoSkillId,
        'audioProviderConfigId': ?audioProviderConfigId,
        'audioSkillId': ?audioSkillId,
        'referenceWorkId': ?referenceWorkId,
        'referenceOrderId': ?referenceOrderId,
        'durationSeconds': ?durationSeconds,
      },
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    if (data == null) {
      throw const ApiException(message: 'AI 工作流计划为空，请稍后重试');
    }
    return CreatorAiWorkflow.fromJson(data);
  }

  Future<CreatorAiWorkflow> confirmWorkflow(String workflowNo) async {
    return _workflowAction(ApiEndpoints.aiWorkflowConfirm(workflowNo));
  }

  Future<CreatorAiWorkflow> cancelWorkflow(String workflowNo) async {
    return _workflowAction(ApiEndpoints.aiWorkflowCancel(workflowNo));
  }

  Future<CreatorAiWorkflow> getWorkflow(String workflowNo) async {
    final data = await _api.get<Map<String, dynamic>>(
      ApiEndpoints.aiWorkflow(workflowNo),
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    if (data == null) {
      throw const ApiException(message: 'AI 工作流不存在');
    }
    return CreatorAiWorkflow.fromJson(data);
  }

  Future<CreatorAiWorkflow> _workflowAction(String path) async {
    final data = await _api.post<Map<String, dynamic>>(
      path,
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    if (data == null) {
      throw const ApiException(message: 'AI 工作流状态为空');
    }
    return CreatorAiWorkflow.fromJson(data);
  }
}
