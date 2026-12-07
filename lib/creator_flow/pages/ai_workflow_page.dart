import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';
import 'package:video_player/video_player.dart';

import '../../core/config/app_config.dart';
import '../../core/network/api_exception.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../creator_flow_provider.dart';
import '../data/creator_ai_repository.dart';
import '../models/creator_workflow.dart';
import '../widgets/creator_widgets.dart';

class AiWorkflowPage extends StatefulWidget {
  const AiWorkflowPage({super.key});

  @override
  State<AiWorkflowPage> createState() => _AiWorkflowPageState();
}

class _AiWorkflowPageState extends State<AiWorkflowPage> {
  final _message = TextEditingController();
  CreatorAiWorkflow? _workflow;
  Timer? _pollTimer;
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _pollTimer?.cancel();
    _message.dispose();
    super.dispose();
  }

  int? get _orderId {
    final work = context.read<CreatorFlowProvider>().workContext;
    if (work?.canGenerate == true && work?.order != null) {
      return work!.order!.id;
    }
    return null;
  }

  Future<void> _createPlan() async {
    final text = _message.text.trim();
    if (text.isEmpty || _busy) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final workflow = await context.read<CreatorAiRepository>().planWorkflow(
        message: text,
        orderId: _orderId,
      );
      if (!mounted) return;
      setState(() => _workflow = workflow);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _confirm() async {
    final workflow = _workflow;
    if (workflow == null || _busy) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final confirmed = await context
          .read<CreatorAiRepository>()
          .confirmWorkflow(workflow.workflowNo);
      if (!mounted) return;
      setState(() => _workflow = confirmed);
      _startPolling();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _cancel() async {
    final workflow = _workflow;
    if (workflow == null || _busy) return;
    setState(() => _busy = true);
    try {
      final canceled = await context.read<CreatorAiRepository>().cancelWorkflow(
        workflow.workflowNo,
      );
      if (!mounted) return;
      _pollTimer?.cancel();
      setState(() => _workflow = canceled);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _startPolling() {
    _pollTimer?.cancel();
    _pollTimer = Timer.periodic(const Duration(seconds: 2), (_) => _poll());
    _poll();
  }

  Future<void> _poll() async {
    final workflow = _workflow;
    if (workflow == null || workflow.finished) {
      _pollTimer?.cancel();
      return;
    }
    try {
      final fresh = await context.read<CreatorAiRepository>().getWorkflow(
        workflow.workflowNo,
      );
      if (!mounted) return;
      setState(() => _workflow = fresh);
      if (fresh.finished) _pollTimer?.cancel();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    final workflow = _workflow;
    return CreatorScreen(
      title: 'AI 多步骤创作',
      onBack: () => context.pop(),
      padding: EdgeInsets.zero,
      child: Column(
        children: [
          Expanded(
            child: ListView(
              padding: const EdgeInsets.fromLTRB(20, 8, 20, 24),
              children: [
                GlassPanel(
                  backgroundColor: AppColors.sage.withValues(alpha: 0.08),
                  borderColor: AppColors.sage.withValues(alpha: 0.2),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          const Icon(
                            Icons.account_tree_outlined,
                            color: AppColors.sage,
                            size: 20,
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: Text(
                              _orderId == null ? '自由创作工作流' : '当前订单工作流',
                              style: Theme.of(context).textTheme.titleSmall,
                            ),
                          ),
                          const Text(
                            'LangChain4j',
                            style: TextStyle(
                              color: AppColors.sage,
                              fontSize: 10.5,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 8),
                      Text(
                        '描述完整流程，AI 会拆成图片、钱包和视频步骤。'
                        '生成任务仍需你确认后执行。',
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 16),
                TextField(
                  controller: _message,
                  minLines: 4,
                  maxLines: 8,
                  maxLength: 2000,
                  enabled: workflow == null,
                  decoration: const InputDecoration(
                    hintText: '例如：生成一张原创商品图，查一下我的余额，再用这张图生成1秒动图',
                    alignLabelWithHint: true,
                  ),
                ),
                if (_error != null) ...[
                  const SizedBox(height: 8),
                  Text(
                    _error!,
                    style: const TextStyle(color: AppColors.statusFailed),
                  ),
                ],
                if (workflow == null)
                  FilledButton.icon(
                    onPressed: _busy ? null : _createPlan,
                    icon: _busy
                        ? const SizedBox(
                            width: 16,
                            height: 16,
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : const Icon(Icons.auto_awesome_rounded),
                    label: Text(_busy ? '正在规划…' : '生成执行计划'),
                  ),
                if (workflow != null) ...[
                  const SizedBox(height: 18),
                  _WorkflowPlanCard(workflow: workflow),
                  const SizedBox(height: 14),
                  _WorkflowProgressCard(workflow: workflow),
                  if (workflow.succeeded) ...[
                    const SizedBox(height: 14),
                    _WorkflowResults(workflow: workflow),
                  ],
                ],
              ],
            ),
          ),
          if (workflow != null)
            SafeArea(
              top: false,
              child: Padding(
                padding: const EdgeInsets.fromLTRB(20, 8, 20, 12),
                child: Row(
                  children: [
                    Expanded(
                      child: OutlinedButton(
                        onPressed: _busy || workflow.finished ? null : _cancel,
                        child: const Text('取消工作流'),
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      flex: 2,
                      child: FilledButton(
                        onPressed: workflow.waitingConfirmation && !_busy
                            ? _confirm
                            : null,
                        child: Text(
                          workflow.waitingConfirmation ? '确认并执行' : '执行中…',
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
        ],
      ),
    );
  }
}

class _WorkflowPlanCard extends StatelessWidget {
  const _WorkflowPlanCard({required this.workflow});

  final CreatorAiWorkflow workflow;

  @override
  Widget build(BuildContext context) {
    return GlassPanel(
      padding: const EdgeInsets.all(14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(workflow.title, style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: 5),
          Text(
            '预计消耗 ${workflow.estimatedCredits} 算力 · ${_statusLabel(workflow.status)}',
            style: Theme.of(context).textTheme.bodySmall,
          ),
          const SizedBox(height: 10),
          for (final step in workflow.steps)
            Padding(
              padding: const EdgeInsets.only(bottom: 7),
              child: Row(
                children: [
                  Icon(_stepIcon(step), size: 18, color: AppColors.sage),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(
                      '${step.stepNo}. ${step.typeLabel}'
                      '${step.durationSeconds == null ? '' : ' · ${step.durationSeconds} 秒'}',
                      style: Theme.of(context).textTheme.bodyMedium,
                    ),
                  ),
                  Text(
                    _stepStatusLabel(step.status),
                    style: Theme.of(context).textTheme.bodySmall?.copyWith(
                      color: step.failed
                          ? AppColors.statusFailed
                          : AppColors.sage,
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

class _WorkflowProgressCard extends StatelessWidget {
  const _WorkflowProgressCard({required this.workflow});

  final CreatorAiWorkflow workflow;

  @override
  Widget build(BuildContext context) {
    final wallet = workflow.walletSnapshot;
    return GlassPanel(
      padding: const EdgeInsets.all(14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('执行进度', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: 8),
          Text(
            _statusLabel(workflow.status),
            style: Theme.of(context).textTheme.bodySmall,
          ),
          if (!workflow.finished) ...[
            const SizedBox(height: 10),
            const LinearProgressIndicator(),
          ],
          if (wallet != null) ...[
            const SizedBox(height: 10),
            Text(
              '钱包：可提现 ¥${_fen(wallet['withdrawableFen'])} · '
              '剩余算力 ${wallet['credits'] ?? '—'}',
              style: Theme.of(context).textTheme.bodyMedium,
            ),
          ],
          for (final step in workflow.steps.where(
            (step) => step.outputJson != null && step.type.startsWith('QUERY_'),
          )) ...[
            const SizedBox(height: 8),
            Text(
              '${step.typeLabel}：${_summarizeOutput(step.outputJson!)}',
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ],
          if (workflow.errorMsg != null) ...[
            const SizedBox(height: 10),
            Text(
              workflow.errorMsg!,
              style: const TextStyle(color: AppColors.statusFailed),
            ),
          ],
        ],
      ),
    );
  }
}

class _WorkflowResults extends StatelessWidget {
  const _WorkflowResults({required this.workflow});

  final CreatorAiWorkflow workflow;

  @override
  Widget build(BuildContext context) {
    return GlassPanel(
      padding: const EdgeInsets.all(14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('生成结果', style: Theme.of(context).textTheme.titleMedium),
          if (workflow.imageResultUrl != null) ...[
            const SizedBox(height: 10),
            ClipRRect(
              borderRadius: BorderRadius.circular(AppSpacing.radiusMd),
              child: Image.network(
                AppConfig.resolveAssetUrl(workflow.imageResultUrl),
                height: 220,
                width: double.infinity,
                fit: BoxFit.cover,
                errorBuilder: (_, _, _) => const SizedBox(
                  height: 120,
                  child: Center(child: Text('图片预览加载失败')),
                ),
              ),
            ),
          ],
          if (workflow.audioResultUrl != null) ...[
            const SizedBox(height: 12),
            _WorkflowAudioPreview(
              url: AppConfig.resolveAssetUrl(workflow.audioResultUrl),
            ),
          ],
          if (workflow.videoResultUrl != null) ...[
            const SizedBox(height: 12),
            _WorkflowVideoPreview(
              url: AppConfig.resolveAssetUrl(workflow.videoResultUrl),
            ),
          ],
        ],
      ),
    );
  }
}

class _WorkflowVideoPreview extends StatefulWidget {
  const _WorkflowVideoPreview({required this.url});

  final String url;

  @override
  State<_WorkflowVideoPreview> createState() => _WorkflowVideoPreviewState();
}

class _WorkflowVideoPreviewState extends State<_WorkflowVideoPreview> {
  late final VideoPlayerController _controller;
  bool _ready = false;

  @override
  void initState() {
    super.initState();
    _controller = VideoPlayerController.networkUrl(Uri.parse(widget.url))
      ..initialize().then((_) {
        if (!mounted) return;
        setState(() => _ready = true);
      });
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    if (!_ready) {
      return const SizedBox(
        height: 120,
        child: Center(child: CircularProgressIndicator()),
      );
    }
    return Column(
      children: [
        AspectRatio(
          aspectRatio: _controller.value.aspectRatio,
          child: VideoPlayer(_controller),
        ),
        IconButton(
          onPressed: () {
            setState(() {
              _controller.value.isPlaying
                  ? _controller.pause()
                  : _controller.play();
            });
          },
          icon: Icon(
            _controller.value.isPlaying
                ? Icons.pause_circle_filled
                : Icons.play_circle_filled,
          ),
        ),
      ],
    );
  }
}

IconData _stepIcon(CreatorAiWorkflowStep step) => switch (step.type) {
  'CREATE_IMAGE' => Icons.image_outlined,
  'QUERY_WALLET' => Icons.account_balance_wallet_outlined,
  'CREATE_VIDEO' => Icons.movie_outlined,
  _ => Icons.circle_outlined,
};

String _stepStatusLabel(String status) => switch (status) {
  'PENDING' => '等待中',
  'RUNNING' => '执行中',
  'SUCCESS' => '已完成',
  'FAILED' => '失败',
  'SKIPPED' => '已跳过',
  _ => status,
};

String _statusLabel(String status) => switch (status) {
  'WAITING_CONFIRMATION' => '等待确认',
  'RUNNING' => '执行中',
  'WAITING_IMAGE' => '图片生成中',
  'WAITING_VIDEO' => '视频生成中',
  'SUCCEEDED' => '已完成',
  'FAILED' => '失败',
  'CANCELED' => '已取消',
  _ => status,
};

String _fen(Object? value) {
  final fen = (value as num?)?.toInt() ?? 0;
  return (fen / 100).toStringAsFixed(2);
}

class _WorkflowAudioPreview extends StatefulWidget {
  const _WorkflowAudioPreview({required this.url});

  final String url;

  @override
  State<_WorkflowAudioPreview> createState() => _WorkflowAudioPreviewState();
}

class _WorkflowAudioPreviewState extends State<_WorkflowAudioPreview> {
  late final VideoPlayerController _controller;
  bool _ready = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _controller = VideoPlayerController.networkUrl(Uri.parse(widget.url));
    _controller
        .initialize()
        .then((_) {
          if (mounted) setState(() => _ready = true);
        })
        .catchError((Object error) {
          if (mounted) setState(() => _error = '音频加载失败：$error');
        });
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: AppColors.gold.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(AppSpacing.radiusMd),
        border: Border.all(color: AppColors.gold.withValues(alpha: 0.2)),
      ),
      child: Row(
        children: [
          IconButton.filled(
            onPressed: _ready
                ? () {
                    setState(() {
                      _controller.value.isPlaying
                          ? _controller.pause()
                          : _controller.play();
                    });
                  }
                : null,
            icon: Icon(
              _controller.value.isPlaying
                  ? Icons.pause_rounded
                  : Icons.play_arrow_rounded,
            ),
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              _error ?? (_ready ? '生成的音频' : '音频加载中…'),
              style: Theme.of(context).textTheme.bodyMedium,
            ),
          ),
        ],
      ),
    );
  }
}

String _summarizeOutput(String raw) {
  try {
    final data = jsonDecode(raw);
    if (data is! Map) return raw;
    final parts = <String>[];
    if (data['title'] != null) parts.add('${data['title']}');
    if (data['statusLabel'] != null) parts.add('${data['statusLabel']}');
    if (data['credits'] != null) parts.add('算力 ${data['credits']}');
    if (data['withdrawableFen'] != null) {
      parts.add('可提现 ¥${_fen(data['withdrawableFen'])}');
    }
    if (data['progress'] != null) parts.add('进度 ${data['progress']}%');
    if (data['canGenerate'] is bool) {
      parts.add(data['canGenerate'] == true ? '可继续生成' : '当前不可生成');
    }
    if (parts.isEmpty) return raw;
    return parts.join(' · ');
  } catch (_) {
    return raw;
  }
}
