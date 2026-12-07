import 'package:flutter/foundation.dart';

import 'creator_workflow.dart';

/// LangChain4j 提示词优化结果。
@immutable
class CreatorPromptOptimization {
  const CreatorPromptOptimization({
    required this.sessionNo,
    required this.prompt,
    required this.negativePrompt,
    required this.style,
    required this.width,
    required this.height,
    required this.reason,
    required this.provider,
    required this.modelName,
    required this.mock,
  });

  final String sessionNo;
  final String prompt;
  final String negativePrompt;
  final String style;
  final int width;
  final int height;
  final String reason;
  final String provider;
  final String modelName;
  final bool mock;

  factory CreatorPromptOptimization.fromJson(Map<String, dynamic> json) {
    return CreatorPromptOptimization(
      sessionNo: json['sessionNo'] as String? ?? '',
      prompt: json['prompt'] as String? ?? '',
      negativePrompt: json['negativePrompt'] as String? ?? '',
      style: json['style'] as String? ?? '',
      width: (json['width'] as num?)?.toInt() ?? 1024,
      height: (json['height'] as num?)?.toInt() ?? 1024,
      reason: json['reason'] as String? ?? '',
      provider: json['provider'] as String? ?? '',
      modelName: json['modelName'] as String? ?? '',
      mock: json['mock'] == true,
    );
  }
}

/// LangChain4j 聊天回复。
@immutable
class CreatorAiChatReply {
  const CreatorAiChatReply({
    required this.sessionNo,
    required this.reply,
    required this.provider,
    required this.modelName,
    required this.mock,
    this.createdAt,
  });

  final String sessionNo;
  final String reply;
  final String provider;
  final String modelName;
  final bool mock;
  final DateTime? createdAt;

  factory CreatorAiChatReply.fromJson(Map<String, dynamic> json) {
    return CreatorAiChatReply(
      sessionNo: json['sessionNo'] as String? ?? '',
      reply: json['reply'] as String? ?? '',
      provider: json['provider'] as String? ?? '',
      modelName: json['modelName'] as String? ?? '',
      mock: json['mock'] == true,
      createdAt: DateTime.tryParse(json['createdAt'] as String? ?? ''),
    );
  }
}

@immutable
class CreatorAiModelOption {
  const CreatorAiModelOption({
    required this.id,
    required this.name,
    required this.vendor,
    required this.type,
    required this.modelName,
    required this.providerImpl,
    required this.real,
  });

  final int id;
  final String name;
  final String vendor;
  final String type;
  final String modelName;
  final String providerImpl;
  final bool real;

  String get displayName =>
      vendor.isEmpty ? name : '$name · $vendor';

  factory CreatorAiModelOption.fromJson(Map<String, dynamic> json) {
    return CreatorAiModelOption(
      id: (json['id'] as num?)?.toInt() ?? 0,
      name: json['name'] as String? ?? '未命名模型',
      vendor: json['vendor'] as String? ?? '',
      type: json['type'] as String? ?? '',
      modelName: json['modelName'] as String? ?? '',
      providerImpl: json['providerImpl'] as String? ?? '',
      real: json['real'] == true,
    );
  }
}

@immutable
class CreatorAiSkillOption {
  const CreatorAiSkillOption({
    required this.id,
    required this.code,
    required this.name,
    required this.type,
    required this.scene,
    required this.description,
    required this.provider,
    required this.modelName,
  });

  final int id;
  final String code;
  final String name;
  final String type;
  final String scene;
  final String description;
  final String provider;
  final String modelName;

  factory CreatorAiSkillOption.fromJson(Map<String, dynamic> json) {
    return CreatorAiSkillOption(
      id: (json['id'] as num?)?.toInt() ?? 0,
      code: json['code'] as String? ?? '',
      name: json['name'] as String? ?? '默认线路',
      type: json['type'] as String? ?? '',
      scene: json['scene'] as String? ?? '',
      description: json['description'] as String? ?? '',
      provider: json['provider'] as String? ?? '',
      modelName: json['modelName'] as String? ?? '',
    );
  }
}

@immutable
class CreatorAiRecentWork {
  const CreatorAiRecentWork({
    required this.id,
    required this.taskId,
    required this.title,
    required this.type,
    required this.coverUrl,
    required this.resourceUrl,
    required this.prompt,
    this.createdAt,
  });

  final int id;
  final int? taskId;
  final String title;
  final String type;
  final String coverUrl;
  final String resourceUrl;
  final String prompt;
  final DateTime? createdAt;

  String get previewUrl =>
      coverUrl.isNotEmpty ? coverUrl : resourceUrl;

  factory CreatorAiRecentWork.fromJson(Map<String, dynamic> json) {
    return CreatorAiRecentWork(
      id: (json['id'] as num?)?.toInt() ?? 0,
      taskId: (json['taskId'] as num?)?.toInt(),
      title: json['title'] as String? ?? '未命名作品',
      type: json['type'] as String? ?? '',
      coverUrl: json['coverUrl'] as String? ?? '',
      resourceUrl: json['resourceUrl'] as String? ?? '',
      prompt: json['prompt'] as String? ?? '',
      createdAt: DateTime.tryParse(json['createdAt'] as String? ?? ''),
    );
  }
}

@immutable
class CreatorAiRecentOrder {
  const CreatorAiRecentOrder({
    required this.orderId,
    required this.orderNo,
    required this.title,
    required this.brandName,
    required this.description,
    required this.mediaType,
    required this.requirements,
    required this.rewardFen,
    this.deadlineAt,
    required this.acceptanceStatus,
  });

  final int orderId;
  final String orderNo;
  final String title;
  final String brandName;
  final String description;
  final String mediaType;
  final List<String> requirements;
  final int? rewardFen;
  final DateTime? deadlineAt;
  final String acceptanceStatus;

  factory CreatorAiRecentOrder.fromJson(Map<String, dynamic> json) {
    final requirements = json['requirements'];
    return CreatorAiRecentOrder(
      orderId: (json['orderId'] as num?)?.toInt() ?? 0,
      orderNo: json['orderNo'] as String? ?? '',
      title: json['title'] as String? ?? '未命名商单',
      brandName: json['brandName'] as String? ?? '',
      description: json['description'] as String? ?? '',
      mediaType: json['mediaType'] as String? ?? '',
      requirements: requirements is List
          ? requirements.whereType<String>().toList()
          : const [],
      rewardFen: (json['rewardFen'] as num?)?.toInt(),
      deadlineAt: DateTime.tryParse(json['deadlineAt'] as String? ?? ''),
      acceptanceStatus: json['acceptanceStatus'] as String? ?? '',
    );
  }

  factory CreatorAiRecentOrder.fromMarketJson(Map<String, dynamic> json) {
    final requirements = json['requirements'];
    return CreatorAiRecentOrder(
      orderId: (json['id'] as num?)?.toInt() ?? 0,
      orderNo: json['orderNo'] as String? ?? '',
      title: json['title'] as String? ?? '未命名商单',
      brandName: json['brandName'] as String? ?? '',
      description: json['description'] as String? ?? '',
      mediaType: json['mediaType'] as String? ?? '',
      requirements: requirements is List
          ? requirements.whereType<String>().toList()
          : const [],
      rewardFen: (json['rewardFen'] as num?)?.toInt(),
      deadlineAt: DateTime.tryParse(json['deadlineAt'] as String? ?? ''),
      acceptanceStatus: '',
    );
  }
}

@immutable
class CreatorAiOptions {
  const CreatorAiOptions({
    required this.chatModels,
    required this.imageModels,
    required this.videoModels,
    required this.audioModels,
    required this.imageSkills,
    required this.videoSkills,
    required this.audioSkills,
    required this.recentWorks,
    required this.recentOrders,
    required this.availableOrders,
  });

  final List<CreatorAiModelOption> chatModels;
  final List<CreatorAiModelOption> imageModels;
  final List<CreatorAiModelOption> videoModels;
  final List<CreatorAiModelOption> audioModels;
  final List<CreatorAiSkillOption> imageSkills;
  final List<CreatorAiSkillOption> videoSkills;
  final List<CreatorAiSkillOption> audioSkills;
  final List<CreatorAiRecentWork> recentWorks;
  final List<CreatorAiRecentOrder> recentOrders;
  final List<CreatorAiRecentOrder> availableOrders;

  static List<T> _list<T>(
    dynamic raw,
    T Function(Map<String, dynamic>) parser,
  ) {
    if (raw is! List) return const [];
    return raw
        .whereType<Map>()
        .map((item) => parser(Map<String, dynamic>.from(item)))
        .toList();
  }

  factory CreatorAiOptions.fromJson(Map<String, dynamic> json) {
    return CreatorAiOptions(
      chatModels: _list(json['chatModels'], CreatorAiModelOption.fromJson),
      imageModels: _list(json['imageModels'], CreatorAiModelOption.fromJson),
      videoModels: _list(json['videoModels'], CreatorAiModelOption.fromJson),
      audioModels: _list(json['audioModels'], CreatorAiModelOption.fromJson),
      imageSkills: _list(json['imageSkills'], CreatorAiSkillOption.fromJson),
      videoSkills: _list(json['videoSkills'], CreatorAiSkillOption.fromJson),
      audioSkills: _list(json['audioSkills'], CreatorAiSkillOption.fromJson),
      recentWorks: _list(json['recentWorks'], CreatorAiRecentWork.fromJson),
      recentOrders: _list(json['recentOrders'], CreatorAiRecentOrder.fromJson),
      availableOrders: _list(
        json['availableOrders'],
        CreatorAiRecentOrder.fromMarketJson,
      ),
    );
  }
}

@immutable
class CreatorAiAssistantResult {
  const CreatorAiAssistantResult({
    required this.kind,
    required this.sessionNo,
    required this.reply,
    required this.provider,
    required this.modelName,
    required this.mock,
    this.workflow,
    required this.candidateWorks,
  });

  final String kind;
  final String sessionNo;
  final String reply;
  final String provider;
  final String modelName;
  final bool mock;
  final CreatorAiWorkflow? workflow;
  final List<CreatorAiRecentWork> candidateWorks;

  factory CreatorAiAssistantResult.fromJson(Map<String, dynamic> json) {
    final workflow = json['workflow'];
    return CreatorAiAssistantResult(
      kind: json['kind'] as String? ?? 'CHAT',
      sessionNo: json['sessionNo'] as String? ?? '',
      reply: json['reply'] as String? ?? '',
      provider: json['provider'] as String? ?? '',
      modelName: json['modelName'] as String? ?? '',
      mock: json['mock'] == true,
      workflow: workflow is Map
          ? CreatorAiWorkflow.fromJson(
              Map<String, dynamic>.from(workflow),
            )
          : null,
      candidateWorks: CreatorAiOptions._list(
        json['candidateWorks'],
        CreatorAiRecentWork.fromJson,
      ),
    );
  }
}
