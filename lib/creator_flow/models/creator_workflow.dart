import 'dart:convert';

import 'package:flutter/foundation.dart';

@immutable
class CreatorAiWorkflow {
  const CreatorAiWorkflow({
    required this.workflowNo,
    required this.title,
    required this.status,
    required this.estimatedCredits,
    required this.orderId,
    required this.canRun,
    required this.reason,
    required this.steps,
    required this.imageTaskId,
    required this.imageResultUrl,
    required this.walletSnapshotJson,
    required this.audioTaskId,
    required this.audioResultUrl,
    required this.videoTaskId,
    required this.videoResultUrl,
    required this.imageProviderName,
    required this.imageSkillName,
    required this.videoProviderName,
    required this.videoSkillName,
    required this.audioProviderName,
    required this.audioSkillName,
    required this.errorMsg,
    required this.createdAt,
    required this.updatedAt,
  });

  final String workflowNo;
  final String title;
  final String status;
  final int estimatedCredits;
  final int? orderId;
  final bool canRun;
  final String? reason;
  final List<CreatorAiWorkflowStep> steps;
  final int? imageTaskId;
  final String? imageResultUrl;
  final String? walletSnapshotJson;
  final int? audioTaskId;
  final String? audioResultUrl;
  final int? videoTaskId;
  final String? videoResultUrl;
  final String? imageProviderName;
  final String? imageSkillName;
  final String? videoProviderName;
  final String? videoSkillName;
  final String? audioProviderName;
  final String? audioSkillName;
  final String? errorMsg;
  final DateTime? createdAt;
  final DateTime? updatedAt;

  bool get finished =>
      status == 'SUCCEEDED' || status == 'FAILED' || status == 'CANCELED';
  bool get succeeded => status == 'SUCCEEDED';
  bool get waitingConfirmation => status == 'WAITING_CONFIRMATION';

  Map<String, dynamic>? get walletSnapshot {
    final raw = walletSnapshotJson;
    if (raw == null || raw.isEmpty) return null;
    try {
      final value = jsonDecode(raw);
      return value is Map ? Map<String, dynamic>.from(value) : null;
    } catch (_) {
      return null;
    }
  }

  factory CreatorAiWorkflow.fromJson(Map<String, dynamic> json) {
    final rawSteps = json['steps'];
    return CreatorAiWorkflow(
      workflowNo: json['workflowNo'] as String? ?? '',
      title: json['title'] as String? ?? 'AI 创作工作流',
      status: json['status'] as String? ?? 'UNKNOWN',
      estimatedCredits: (json['estimatedCredits'] as num?)?.toInt() ?? 0,
      orderId: (json['orderId'] as num?)?.toInt(),
      canRun: json['canRun'] == true,
      reason: json['reason'] as String?,
      steps: rawSteps is List
          ? rawSteps
                .whereType<Map>()
                .map(
                  (item) => CreatorAiWorkflowStep.fromJson(
                    Map<String, dynamic>.from(item),
                  ),
                )
                .toList()
          : const [],
      imageTaskId: (json['imageTaskId'] as num?)?.toInt(),
      imageResultUrl: json['imageResultUrl'] as String?,
      walletSnapshotJson: json['walletSnapshotJson'] as String?,
      audioTaskId: (json['audioTaskId'] as num?)?.toInt(),
      audioResultUrl: json['audioResultUrl'] as String?,
      videoTaskId: (json['videoTaskId'] as num?)?.toInt(),
      videoResultUrl: json['videoResultUrl'] as String?,
      imageProviderName: json['imageProviderName'] as String?,
      imageSkillName: json['imageSkillName'] as String?,
      videoProviderName: json['videoProviderName'] as String?,
      videoSkillName: json['videoSkillName'] as String?,
      audioProviderName: json['audioProviderName'] as String?,
      audioSkillName: json['audioSkillName'] as String?,
      errorMsg: json['errorMsg'] as String?,
      createdAt: DateTime.tryParse(json['createdAt'] as String? ?? ''),
      updatedAt: DateTime.tryParse(json['updatedAt'] as String? ?? ''),
    );
  }
}

@immutable
class CreatorAiWorkflowStep {
  const CreatorAiWorkflowStep({
    required this.stepNo,
    required this.key,
    required this.dependsOn,
    required this.type,
    required this.typeLabel,
    required this.status,
    required this.prompt,
    required this.negativePrompt,
    required this.durationSeconds,
    required this.relatedTaskId,
    required this.outputJson,
    required this.errorMsg,
  });

  final int stepNo;
  final String key;
  final List<String> dependsOn;
  final String type;
  final String typeLabel;
  final String status;
  final String? prompt;
  final String? negativePrompt;
  final int? durationSeconds;
  final int? relatedTaskId;
  final String? outputJson;
  final String? errorMsg;

  bool get running => status == 'RUNNING';
  bool get success => status == 'SUCCESS';
  bool get failed => status == 'FAILED';

  factory CreatorAiWorkflowStep.fromJson(Map<String, dynamic> json) {
    final deps = json['dependsOn'];
    return CreatorAiWorkflowStep(
      stepNo: (json['stepNo'] as num?)?.toInt() ?? 0,
      key: json['key'] as String? ?? '',
      dependsOn: deps is List ? deps.whereType<String>().toList() : const [],
      type: json['type'] as String? ?? '',
      typeLabel: json['typeLabel'] as String? ?? '步骤',
      status: json['status'] as String? ?? 'PENDING',
      prompt: json['prompt'] as String?,
      negativePrompt: json['negativePrompt'] as String?,
      durationSeconds: (json['durationSeconds'] as num?)?.toInt(),
      relatedTaskId: (json['relatedTaskId'] as num?)?.toInt(),
      outputJson: json['outputJson'] as String?,
      errorMsg: json['errorMsg'] as String?,
    );
  }
}
