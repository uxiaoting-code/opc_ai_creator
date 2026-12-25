import 'dart:async';

import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';
import 'package:video_player/video_player.dart';

import '../../core/config/app_config.dart';
import '../../core/network/api_exception.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../../data/models/task_model.dart';
import '../../data/repositories/task_repository.dart';
import '../data/creator_agent_skill_repository.dart';
import '../data/creator_ai_repository.dart';
import '../models/creator_ai.dart';
import '../models/creator_workflow.dart';
import '../widgets/creator_widgets.dart';

class CreatorAiAssistantPage extends StatefulWidget {
  const CreatorAiAssistantPage({super.key});

  @override
  State<CreatorAiAssistantPage> createState() => _CreatorAiAssistantPageState();
}

class _CreatorAiAssistantPageState extends State<CreatorAiAssistantPage> {
  static const _originalRewritePrompt =
      '请把刚才的方案改成完全原创的科幻重甲反派角色，不参考任何现有影视、游戏或动漫角色；'
      '移除紫色皮肤、无限宝石手套等现有作品特征，其他构图和光影要求尽量保留。'
      '先给我新计划，不要自动执行。';
  final _input = TextEditingController();
  final _inputFocus = FocusNode();
  final _scroll = ScrollController();
  final List<_AssistantMessage> _messages = [
    const _AssistantMessage(
      role: _AssistantRole.assistant,
      text:
          '我是 AI 创作助手。你可以随意描述任务，例如“参考最近商单做一张主图，'
          '再用这张图生成1秒视频，同时查一下余额”。接单不会锁定助手；'
          '需要参考商单时再点“参考商单”。我会先给出计划，确认后自动执行。',
    ),
  ];
  String? _sessionNo;
  CreatorAiOptions? _options;
  bool _loadingOptions = true;
  bool _sending = false;
  Timer? _workflowTimer;
  int? _workflowMessageIndex;
  final Map<int, Timer> _agentSkillTimers = {};
  int? _chatProviderId;
  int? _imageProviderId;
  int? _imageSkillId;
  int? _videoProviderId;
  int? _videoSkillId;
  int? _audioProviderId;
  int? _audioSkillId;
  List<Map<String, dynamic>> _agentSkills = const [];
  String? _selectedAgentSkillCode;
  CreatorAiRecentWork? _referenceWork;
  CreatorAiRecentOrder? _referenceOrder;

  @override
  void initState() {
    super.initState();
    _loadOptions();
    _loadAgentSkills();
  }

  @override
  void dispose() {
    _workflowTimer?.cancel();
    for (final timer in _agentSkillTimers.values) {
      timer.cancel();
    }
    _agentSkillTimers.clear();
    _inputFocus.dispose();
    _input.dispose();
    _scroll.dispose();
    super.dispose();
  }

  String get _contextLabel {
    final order = _referenceOrder;
    return order == null
        ? '自由创作 · 接单状态不会锁定助手'
        : '参考商单：${order.title}';
  }

  int? get _explicitAcceptedOrderId {
    final order = _referenceOrder;
    if (order == null) return null;
    final status = order.acceptanceStatus.toUpperCase();
    return status == 'ACCEPTED' || status == 'REJECTED' ? order.orderId : null;
  }

  Future<void> _loadOptions() async {
    try {
      final options = await context.read<CreatorAiRepository>().options();
      if (!mounted) return;
      setState(() {
        _options = options;
        _chatProviderId =
            _retainModelId(options.chatModels, _chatProviderId) ??
            _preferredModelId(options.chatModels);
        _imageProviderId =
            _retainModelId(options.imageModels, _imageProviderId) ??
            _preferredModelId(options.imageModels);
        _videoProviderId =
            _retainModelId(options.videoModels, _videoProviderId) ??
            _preferredModelId(options.videoModels);
        _audioProviderId =
            _retainModelId(options.audioModels, _audioProviderId) ??
            _preferredModelId(options.audioModels);
        // 创作线路默认保持“自动线路”，由后端根据用户原话匹配；
        // 只有用户在生成配置里明确选择后，才把线路 ID 随请求发送。
        _imageSkillId = _retainSkillId(options.imageSkills, _imageSkillId);
        _videoSkillId = _retainSkillId(options.videoSkills, _videoSkillId);
        _audioSkillId = _retainSkillId(options.audioSkills, _audioSkillId);
        _loadingOptions = false;
      });
    } on ApiException catch (error) {
      if (!mounted) return;
      setState(() => _loadingOptions = false);
      _showError(error.message);
    }
  }

  Future<void> _loadAgentSkills() async {
    try {
      final skills = await context.read<CreatorAgentSkillRepository>().list();
      if (mounted) setState(() => _agentSkills = skills);
    } on ApiException {
      // 技能目录不可用时不阻塞通用 AI 助手。
    }
  }

  String get _agentSkillLabel {
    final code = _selectedAgentSkillCode;
    if (code == null) return '通用助手';
    for (final skill in _agentSkills) {
      if (skill['code'] == code) return skill['name'] as String? ?? code;
    }
    return code;
  }

  Future<void> _send([String? preset]) async {
    final text = (preset ?? _input.text).trim();
    if (text.isEmpty || _sending) return;
    _input.clear();
    setState(() {
      _messages.add(_AssistantMessage(role: _AssistantRole.user, text: text));
      _sending = true;
    });
    _scrollToBottom();

    try {
      if (_selectedAgentSkillCode == null) {
        await _sendAssistant(text);
      } else {
        await _sendAgentSkill(text);
      }
    } on ApiException catch (error) {
      _showError(error.message);
    } catch (error) {
      _showError('AI 助手执行失败：$error');
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  Future<void> _sendAgentSkill(String text) async {
    final code = _selectedAgentSkillCode;
    if (code == null) return;
    final result = await context.read<CreatorAgentSkillRepository>().run(
          code: code,
          message: text,
          orderId: _explicitAcceptedOrderId,
          providerConfigId: _chatProviderId,
        );
    if (!mounted) return;
    setState(() {
      _messages.add(
        _AssistantMessage(
          role: _AssistantRole.assistant,
          text: result['reply'] as String? ?? '方案已生成',
          mock: result['mock'] == true,
          agentSkillRun: result,
        ),
      );
    });
    _scrollToBottom();
  }

  Future<void> _confirmAgentSkill(_AssistantMessage message) async {
    final run = message.agentSkillRun;
    if (run == null || _sending) return;
    final messageIndex = _messages.indexOf(message);
    if (messageIndex < 0) return;
    final plan = run['plan'] is Map
        ? Map<String, dynamic>.from(run['plan'] as Map)
        : <String, dynamic>{};
    final list = (plan['recommendations'] as List? ?? const [])
        .whereType<Map>()
        .map((item) => Map<String, dynamic>.from(item))
        .toList();
    if (list.isEmpty) return _showError('技能方案中没有可执行推荐');
    final item = list.first;
    final styleId = (item['styleId'] as num?)?.toInt();
    final modelId = (item['providerConfigId'] as num?)?.toInt();
    if (styleId == null || modelId == null) {
      return _showError('方案缺少可用风格或模型，请重新运行技能');
    }
    setState(() => _sending = true);
    try {
      final raw = await context.read<CreatorAgentSkillRepository>().confirm(
            runNo: run['runNo'] as String,
            styleId: styleId,
            providerConfigId: modelId,
            prompt: item['prompt'] as String? ?? '',
            negativePrompt: item['negativePrompt'] as String?,
            params: item['params'] is Map
                ? Map<String, dynamic>.from(item['params'] as Map)
                : null,
          );
      if (!mounted) return;
      final task = TaskModel.fromJson(raw);
      _setAgentSkillTask(messageIndex, task);
      _scrollToBottom();
      _startAgentSkillPolling(messageIndex, task.id);
    } on ApiException catch (error) {
      _showError(error.message);
    } catch (error) {
      _showError('确认生成失败：$error');
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  void _setAgentSkillTask(int messageIndex, TaskModel task) {
    if (messageIndex < 0 || messageIndex >= _messages.length) return;
    final current = _messages[messageIndex];
    if (current.agentSkillRun == null) return;
    setState(() {
      _messages[messageIndex] = _AssistantMessage(
        role: current.role,
        text: current.text,
        mock: current.mock,
        agentSkillRun: current.agentSkillRun,
        agentSkillTask: task,
      );
    });
  }

  void _startAgentSkillPolling(int messageIndex, int taskId) {
    _agentSkillTimers.remove(messageIndex)?.cancel();
    _agentSkillTimers[messageIndex] = Timer.periodic(
      const Duration(seconds: 2),
      (_) => _pollAgentSkill(messageIndex, taskId),
    );
    _pollAgentSkill(messageIndex, taskId);
  }

  Future<void> _pollAgentSkill(int messageIndex, int taskId) async {
    try {
      final fresh = await context.read<TaskRepository>().fetchDetail(taskId);
      if (!mounted ||
          messageIndex < 0 ||
          messageIndex >= _messages.length ||
          _messages[messageIndex].agentSkillRun == null) {
        _agentSkillTimers.remove(messageIndex)?.cancel();
        return;
      }
      final wasFinished =
          _messages[messageIndex].agentSkillTask?.finished ?? false;
      _setAgentSkillTask(messageIndex, fresh);
      if (fresh.finished) {
        _agentSkillTimers.remove(messageIndex)?.cancel();
        if (!wasFinished) _scrollToBottom();
        if (fresh.status == TaskStatus.success && fresh.hasResult) {
          await _refreshGeneratedReference(
            taskId: fresh.id,
            resultUrl: fresh.resultUrl,
          );
        } else {
          await _loadOptions();
        }
      }
    } on ApiException catch (error) {
      if (mounted) _showError(error.message);
    }
  }

  Future<void> _refreshGeneratedReference({
    int? taskId,
    String? resultUrl,
  }) async {
    await _loadOptions();
    if (!mounted) return;
    CreatorAiRecentWork? generated;
    for (final work in _options?.recentWorks ?? const <CreatorAiRecentWork>[]) {
      if ((taskId != null && work.taskId == taskId) ||
          (resultUrl != null &&
              resultUrl.isNotEmpty &&
              work.resourceUrl == resultUrl)) {
        generated = work;
        break;
      }
    }
    if (generated != null) {
      setState(() => _referenceWork = generated);
    }
  }

  void _prefillAgentSkillRefine(TaskModel task) {
    final prompt = task.prompt?.trim() ?? '';
    final excerpt = prompt.length > 140
        ? '${prompt.substring(0, 140)}…'
        : prompt;
    final prefix = excerpt.isEmpty
        ? '请基于刚才的生成结果继续调整，生成一个新方案：'
        : '请基于刚才的结果继续调整，原提示词：$excerpt。我的修改要求是：';
    _input.value = TextEditingValue(
      text: prefix,
      selection: TextSelection.collapsed(offset: prefix.length),
    );
    _inputFocus.requestFocus();
    _scrollToBottom();
  }

  Future<void> _openAgentSkillPicker() async {
    final selected = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: AppColors.cream,
      showDragHandle: true,
      builder: (context) => SafeArea(
        child: ListView(
          shrinkWrap: true,
          padding: const EdgeInsets.fromLTRB(16, 0, 16, 20),
          children: [
            ListTile(
              leading: const Icon(Icons.chat_bubble_outline_rounded),
              title: const Text('通用助手'),
              subtitle: const Text('自由对话，自动判断查询、创作计划等意图'),
              trailing: _selectedAgentSkillCode == null
                  ? const Icon(Icons.check_rounded, color: AppColors.sage)
                  : null,
              onTap: () => Navigator.pop(context, ''),
            ),
            ..._agentSkills.map((skill) => ListTile(
                  leading: Text(
                    skill['icon'] as String? ?? '✨',
                    style: const TextStyle(fontSize: 22),
                  ),
                  title: Text(skill['name'] as String? ?? 'AI 技能'),
                  subtitle: Text(skill['description'] as String? ?? ''),
                  trailing: _selectedAgentSkillCode == skill['code']
                      ? const Icon(Icons.check_rounded, color: AppColors.sage)
                      : null,
                  onTap: () =>
                      Navigator.pop(context, skill['code'] as String),
                )),
          ],
        ),
      ),
    );
    if (selected == null || !mounted) return;
    setState(() {
      _selectedAgentSkillCode = selected.isEmpty ? null : selected;
    });
  }

  Future<void> _sendAssistant(String text) async {
    final result = await context.read<CreatorAiRepository>().assistant(
      message: text,
      sessionNo: _sessionNo,
      chatProviderConfigId: _chatProviderId,
      imageProviderConfigId: _imageProviderId,
      imageSkillId: _imageSkillId,
      videoProviderConfigId: _videoProviderId,
      videoSkillId: _videoSkillId,
      audioProviderConfigId: _audioProviderId,
      audioSkillId: _audioSkillId,
      referenceWorkId: _referenceWork?.id,
      referenceOrderId: _referenceOrder?.orderId,
    );
    if (!mounted) return;
    setState(() {
      _sessionNo = result.sessionNo;
      if (result.workflow != null) {
        _messages.add(
          _AssistantMessage(
            role: _AssistantRole.assistant,
            text: '',
            workflow: result.workflow,
          ),
        );
        _workflowMessageIndex = _messages.length - 1;
      } else {
        _messages.add(
          _AssistantMessage(
            role: _AssistantRole.assistant,
            text: result.reply,
            mock: result.mock,
          ),
        );
      }
    });
    _scrollToBottom();
  }

  int? _preferredModelId(List<CreatorAiModelOption> models) {
    if (models.isEmpty) return null;
    for (final model in models) {
      if (model.real) return model.id;
    }
    return models.first.id;
  }

  int? _retainModelId(
    List<CreatorAiModelOption> models,
    int? currentId,
  ) {
    if (currentId == null) return null;
    for (final model in models) {
      if (model.id == currentId) return currentId;
    }
    return null;
  }

  int? _retainSkillId(
    List<CreatorAiSkillOption> skills,
    int? currentId,
  ) {
    if (currentId == null) return null;
    for (final skill in skills) {
      if (skill.id == currentId) return currentId;
    }
    return null;
  }

  String _modelLabel(
    List<CreatorAiModelOption> models,
    int? selectedId, {
    String fallback = '自动',
  }) {
    if (selectedId == null) return fallback;
    for (final model in models) {
      if (model.id == selectedId) return model.name;
    }
    return fallback;
  }

  Widget _settingSection(
    BuildContext context, {
    required String title,
    required List<CreatorAiModelOption> models,
    List<CreatorAiSkillOption> skills = const [],
    required int? selectedModelId,
    required ValueChanged<int?> onModelChanged,
    int? selectedSkillId,
    ValueChanged<int?>? onSkillChanged,
  }) {
    return Container(
      margin: const EdgeInsets.only(bottom: 14),
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: Colors.white.withValues(alpha: 0.86),
        borderRadius: BorderRadius.circular(AppSpacing.radiusMd),
        border: Border.all(color: AppColors.sage.withValues(alpha: 0.14)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(title, style: Theme.of(context).textTheme.titleSmall),
          const SizedBox(height: 10),
          if (models.isEmpty)
            const Text('暂无可选模型，将使用后台自动配置')
          else
            InputDecorator(
              decoration: const InputDecoration(
                labelText: '模型',
                isDense: true,
              ),
              child: DropdownButtonHideUnderline(
                child: DropdownButton<int>(
                  isExpanded: true,
                  value: selectedModelId ?? 0,
                  items: [
                    const DropdownMenuItem(value: 0, child: Text('自动选择')),
                    for (final model in models)
                      DropdownMenuItem(
                        value: model.id,
                        child: Text(
                          '${model.name}${model.real ? '' : ' · Mock'}',
                          overflow: TextOverflow.ellipsis,
                        ),
                      ),
                  ],
                  onChanged: (value) =>
                      onModelChanged(value == null || value == 0 ? null : value),
                ),
              ),
            ),
          if (skills.isNotEmpty && onSkillChanged != null) ...[
            const SizedBox(height: 10),
            InputDecorator(
              decoration: const InputDecoration(
                labelText: '创作线路',
                isDense: true,
              ),
              child: DropdownButtonHideUnderline(
                child: DropdownButton<int>(
                  isExpanded: true,
                  value: selectedSkillId ?? 0,
                  items: [
                    const DropdownMenuItem(value: 0, child: Text('自动线路')),
                    for (final skill in skills)
                      DropdownMenuItem(
                        value: skill.id,
                        child: Text(
                          skill.name,
                          overflow: TextOverflow.ellipsis,
                        ),
                      ),
                  ],
                  onChanged: (value) => onSkillChanged(
                    value == null || value == 0 ? null : value,
                  ),
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }

  Future<void> _openGenerationSettings() async {
    final options = _options;
    if (options == null) return;
    final result = await showModalBottomSheet<_AiGenerationSelection>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      backgroundColor: Colors.transparent,
      builder: (context) {
        var draft = _AiGenerationSelection(
          chatProviderId: _chatProviderId,
          imageProviderId: _imageProviderId,
          imageSkillId: _imageSkillId,
          videoProviderId: _videoProviderId,
          videoSkillId: _videoSkillId,
          audioProviderId: _audioProviderId,
          audioSkillId: _audioSkillId,
        );
        return StatefulBuilder(
          builder: (context, setSheetState) {
            return Container(
              constraints: BoxConstraints(
                maxHeight: MediaQuery.sizeOf(context).height * 0.86,
              ),
              decoration: const BoxDecoration(
                color: AppColors.cream,
                borderRadius: BorderRadius.vertical(
                  top: Radius.circular(AppSpacing.radiusLg),
                ),
              ),
              child: Column(
                children: [
                  Padding(
                    padding: const EdgeInsets.fromLTRB(20, 16, 12, 8),
                    child: Row(
                      children: [
                        Expanded(
                          child: Text(
                            'AI 生成配置',
                            style: Theme.of(context).textTheme.titleMedium,
                          ),
                        ),
                        IconButton(
                          onPressed: () => Navigator.of(context).pop(),
                          icon: const Icon(Icons.close_rounded),
                        ),
                      ],
                    ),
                  ),
                  Expanded(
                    child: SingleChildScrollView(
                      padding: const EdgeInsets.fromLTRB(20, 4, 20, 16),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          _settingSection(
                            context,
                            title: '对话模型',
                            models: options.chatModels,
                            selectedModelId: draft.chatProviderId,
                            onModelChanged: (value) => setSheetState(
                              () => draft = draft.copyWith(
                                chatProviderId: value,
                              ),
                            ),
                          ),
                          _settingSection(
                            context,
                            title: '图片生成',
                            models: options.imageModels,
                            skills: options.imageSkills,
                            selectedModelId: draft.imageProviderId,
                            selectedSkillId: draft.imageSkillId,
                            onModelChanged: (value) => setSheetState(
                              () => draft = draft.copyWith(
                                imageProviderId: value,
                              ),
                            ),
                            onSkillChanged: (value) => setSheetState(
                              () => draft = draft.copyWith(imageSkillId: value),
                            ),
                          ),
                          _settingSection(
                            context,
                            title: '视频生成',
                            models: options.videoModels,
                            skills: options.videoSkills,
                            selectedModelId: draft.videoProviderId,
                            selectedSkillId: draft.videoSkillId,
                            onModelChanged: (value) => setSheetState(
                              () => draft = draft.copyWith(
                                videoProviderId: value,
                              ),
                            ),
                            onSkillChanged: (value) => setSheetState(
                              () => draft = draft.copyWith(videoSkillId: value),
                            ),
                          ),
                          _settingSection(
                            context,
                            title: '音频生成',
                            models: options.audioModels,
                            skills: options.audioSkills,
                            selectedModelId: draft.audioProviderId,
                            selectedSkillId: draft.audioSkillId,
                            onModelChanged: (value) => setSheetState(
                              () => draft = draft.copyWith(
                                audioProviderId: value,
                              ),
                            ),
                            onSkillChanged: (value) => setSheetState(
                              () => draft = draft.copyWith(audioSkillId: value),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(20, 8, 20, 18),
                    child: SizedBox(
                      width: double.infinity,
                      child: FilledButton(
                        onPressed: () => Navigator.of(context).pop(draft),
                        child: const Text('应用配置'),
                      ),
                    ),
                  ),
                ],
              ),
            );
          },
        );
      },
    );
    if (result == null || !mounted) return;
    setState(() {
      _chatProviderId = result.chatProviderId;
      _imageProviderId = result.imageProviderId;
      _imageSkillId = result.imageSkillId;
      _videoProviderId = result.videoProviderId;
      _videoSkillId = result.videoSkillId;
      _audioProviderId = result.audioProviderId;
      _audioSkillId = result.audioSkillId;
    });
  }

  Future<void> _openReferenceWorkPicker() async {
    final works = _options?.recentWorks
            .where((work) => work.type.toUpperCase() == 'IMAGE')
            .toList() ??
        const <CreatorAiRecentWork>[];
    if (works.isEmpty) {
      _showError('还没有可用的图片作品，请先生成一张图片');
      return;
    }
    final selectedId = await showModalBottomSheet<int>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      backgroundColor: Colors.transparent,
      builder: (context) => Container(
        constraints: BoxConstraints(
          maxHeight: MediaQuery.sizeOf(context).height * 0.78,
        ),
        decoration: const BoxDecoration(
          color: AppColors.cream,
          borderRadius: BorderRadius.vertical(
            top: Radius.circular(AppSpacing.radiusLg),
          ),
        ),
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 16, 12, 8),
              child: Row(
                children: [
                  Expanded(
                    child: Text(
                      '选择参考作品',
                      style: Theme.of(context).textTheme.titleMedium,
                    ),
                  ),
                  TextButton(
                    onPressed: () => Navigator.of(context).pop(0),
                    child: const Text('不使用'),
                  ),
                ],
              ),
            ),
            Expanded(
              child: GridView.builder(
                padding: const EdgeInsets.fromLTRB(16, 8, 16, 20),
                gridDelegate:
                    const SliverGridDelegateWithFixedCrossAxisCount(
                      crossAxisCount: 2,
                      mainAxisSpacing: 10,
                      crossAxisSpacing: 10,
                      childAspectRatio: 0.9,
                    ),
                itemCount: works.length,
                itemBuilder: (context, index) {
                  final work = works[index];
                  final selected = work.id == _referenceWork?.id;
                  return InkWell(
                    borderRadius: BorderRadius.circular(AppSpacing.radiusMd),
                    onTap: () => Navigator.of(context).pop(work.id),
                    child: Container(
                      clipBehavior: Clip.antiAlias,
                      decoration: BoxDecoration(
                        color: Colors.white,
                        borderRadius: BorderRadius.circular(
                          AppSpacing.radiusMd,
                        ),
                        border: Border.all(
                          color: selected
                              ? AppColors.sage
                              : Colors.white.withValues(alpha: 0.9),
                          width: selected ? 2 : 1,
                        ),
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Expanded(
                            child: Image.network(
                              AppConfig.resolveAssetUrl(work.previewUrl),
                              width: double.infinity,
                              fit: BoxFit.cover,
                              errorBuilder: (_, _, _) => const Center(
                                child: Icon(Icons.broken_image_outlined),
                              ),
                            ),
                          ),
                          Padding(
                            padding: const EdgeInsets.all(8),
                            child: Text(
                              work.title,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: Theme.of(context).textTheme.bodySmall,
                            ),
                          ),
                        ],
                      ),
                    ),
                  );
                },
              ),
            ),
          ],
        ),
      ),
    );
    if (selectedId == null || !mounted) return;
    setState(() {
      if (selectedId == 0) {
        _referenceWork = null;
      } else {
        _referenceWork = null;
        for (final work in works) {
          if (work.id == selectedId) {
            _referenceWork = work;
            break;
          }
        }
      }
    });
  }

  Future<void> _openReferenceOrderPicker() async {
    final seen = <int>{};
    final orders = <CreatorAiRecentOrder>[];
    for (final order in [
      ...?_options?.recentOrders,
      ...?_options?.availableOrders,
    ]) {
      if (seen.add(order.orderId)) orders.add(order);
    }
    if (orders.isEmpty) {
      _showError('还没有可选商单，可以先在接单大厅找商单');
      return;
    }
    final selectedId = await showModalBottomSheet<int>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      backgroundColor: Colors.transparent,
      builder: (context) => Container(
        constraints: BoxConstraints(
          maxHeight: MediaQuery.sizeOf(context).height * 0.78,
        ),
        decoration: const BoxDecoration(
          color: AppColors.cream,
          borderRadius: BorderRadius.vertical(
            top: Radius.circular(AppSpacing.radiusLg),
          ),
        ),
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 16, 12, 8),
              child: Row(
                children: [
                  Expanded(
                    child: Text(
                      '选择参考商单',
                      style: Theme.of(context).textTheme.titleMedium,
                    ),
                  ),
                  TextButton(
                    onPressed: () => Navigator.of(context).pop(0),
                    child: const Text('不使用'),
                  ),
                ],
              ),
            ),
            Expanded(
              child: ListView.separated(
                padding: const EdgeInsets.fromLTRB(16, 8, 16, 20),
                itemCount: orders.length,
                separatorBuilder: (_, _) => const SizedBox(height: 8),
                itemBuilder: (context, index) {
                  final order = orders[index];
                  final selected = order.orderId == _referenceOrder?.orderId;
                  return ListTile(
                    tileColor: Colors.white,
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(AppSpacing.radiusMd),
                      side: BorderSide(
                        color: selected
                            ? AppColors.sage
                            : Colors.white.withValues(alpha: 0.9),
                        width: selected ? 2 : 1,
                      ),
                    ),
                    title: Text(order.title),
                    subtitle: Text(
                      '${order.brandName.isEmpty ? '未知品牌' : order.brandName}'
                      ' · ${order.mediaType}'
                      '${order.acceptanceStatus.isEmpty ? '' : ' · ${order.acceptanceStatus}'}',
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                    ),
                    trailing: const Icon(Icons.chevron_right_rounded),
                    onTap: () => Navigator.of(context).pop(order.orderId),
                  );
                },
              ),
            ),
          ],
        ),
      ),
    );
    if (selectedId == null || !mounted) return;
    setState(() {
      if (selectedId == 0) {
        _referenceOrder = null;
      } else {
        _referenceOrder = null;
        for (final order in orders) {
          if (order.orderId == selectedId) {
            _referenceOrder = order;
            break;
          }
        }
      }
    });
  }

  Future<void> _confirmWorkflow(CreatorAiWorkflow workflow) async {
    if (_sending) return;
    setState(() => _sending = true);
    try {
      final confirmed = await context
          .read<CreatorAiRepository>()
          .confirmWorkflow(workflow.workflowNo);
      if (!mounted) return;
      _replaceWorkflow(confirmed);
      _startWorkflowPolling(confirmed.workflowNo);
    } on ApiException catch (error) {
      _showError(error.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  Future<void> _cancelWorkflow(CreatorAiWorkflow workflow) async {
    if (_sending) return;
    setState(() => _sending = true);
    try {
      final canceled = await context.read<CreatorAiRepository>().cancelWorkflow(
        workflow.workflowNo,
      );
      if (!mounted) return;
      _workflowTimer?.cancel();
      _replaceWorkflow(canceled);
    } on ApiException catch (error) {
      _showError(error.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  void _startWorkflowPolling(String workflowNo) {
    _workflowTimer?.cancel();
    _workflowTimer = Timer.periodic(
      const Duration(seconds: 2),
      (_) => _pollWorkflow(workflowNo),
    );
    _pollWorkflow(workflowNo);
  }

  Future<void> _pollWorkflow(String workflowNo) async {
    try {
      final workflow = await context.read<CreatorAiRepository>().getWorkflow(
        workflowNo,
      );
      if (!mounted) return;
      _replaceWorkflow(workflow);
      if (workflow.finished) {
        _workflowTimer?.cancel();
        if (workflow.imageTaskId != null &&
            workflow.imageResultUrl != null &&
            workflow.imageResultUrl!.isNotEmpty) {
          await _refreshGeneratedReference(
            taskId: workflow.imageTaskId,
            resultUrl: workflow.imageResultUrl,
          );
        } else {
          await _loadOptions();
        }
      }
    } on ApiException catch (error) {
      if (mounted) _showError(error.message);
    }
  }

  void _replaceWorkflow(CreatorAiWorkflow workflow) {
    final index = _workflowMessageIndex;
    if (index == null || index < 0 || index >= _messages.length) return;
    setState(() {
      _messages[index] = _AssistantMessage(
        role: _AssistantRole.assistant,
        text: '',
        workflow: workflow,
      );
    });
    _scrollToBottom();
  }

  void _scrollToBottom() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!_scroll.hasClients) return;
      _scroll.animateTo(
        _scroll.position.maxScrollExtent,
        duration: const Duration(milliseconds: 240),
        curve: Curves.easeOut,
      );
    });
  }

  void _showError(String message) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
  }

  @override
  Widget build(BuildContext context) {
    return CreatorScreen(
      title: 'AI 创作助手',
      onBack: () => Navigator.of(context).pop(),
      padding: EdgeInsets.zero,
      child: Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 8, 20, 10),
            child: GlassPanel(
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
              backgroundColor: AppColors.sage.withValues(alpha: 0.08),
              borderColor: AppColors.sage.withValues(alpha: 0.2),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      const Icon(
                        Icons.auto_awesome_rounded,
                        color: AppColors.sage,
                        size: 20,
                      ),
                      const SizedBox(width: 9),
                      Expanded(
                        child: Text(
                          _contextLabel,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: Theme.of(context).textTheme.labelLarge,
                        ),
                      ),
                      const SizedBox(width: 8),
                      Text(
                        _loadingOptions ? '加载配置…' : 'LangChain4j',
                        style: const TextStyle(
                          color: AppColors.sage,
                          fontSize: 10.5,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                    ],
                  ),
                  if (_options != null) ...[
                    const SizedBox(height: 9),
                    Wrap(
                      spacing: 7,
                      runSpacing: 7,
                      children: [
                        _ConfigChip(
                          icon: Icons.auto_fix_high_rounded,
                          label: '技能 $_agentSkillLabel',
                          active: _selectedAgentSkillCode != null,
                          onTap: _openAgentSkillPicker,
                        ),
                        _ConfigChip(
                          icon: Icons.image_outlined,
                          label:
                              '图片 ${_modelLabel(_options!.imageModels, _imageProviderId)}',
                          onTap: _openGenerationSettings,
                        ),
                        _ConfigChip(
                          icon: Icons.movie_outlined,
                          label:
                              '视频 ${_modelLabel(_options!.videoModels, _videoProviderId)}',
                          onTap: _openGenerationSettings,
                        ),
                        _ConfigChip(
                          icon: Icons.graphic_eq_rounded,
                          label:
                              '音频 ${_modelLabel(_options!.audioModels, _audioProviderId)}',
                          onTap: _openGenerationSettings,
                        ),
                        _ConfigChip(
                          icon: Icons.collections_outlined,
                          label: _referenceWork == null
                              ? '参考作品'
                              : '参考 ${_referenceWork!.title}',
                          active: _referenceWork != null,
                          onTap: _openReferenceWorkPicker,
                        ),
                        _ConfigChip(
                          icon: Icons.receipt_long_outlined,
                          label: _referenceOrder == null
                              ? '参考商单'
                              : '参考 ${_referenceOrder!.title}',
                          active: _referenceOrder != null,
                          onTap: _openReferenceOrderPicker,
                        ),
                        _ConfigChip(
                          icon: Icons.tune_rounded,
                          label: '生成配置',
                          onTap: _openGenerationSettings,
                        ),
                      ],
                    ),
                  ],
                ],
              ),
            ),
          ),
          Expanded(
            child: ListView.builder(
              controller: _scroll,
              padding: const EdgeInsets.fromLTRB(20, 8, 20, 16),
              itemCount: _messages.length + 1,
              itemBuilder: (context, index) {
                if (index == 0) return _QuickPrompts(onTap: _send);
                final message = _messages[index - 1];
                if (message.workflow != null) {
                  return _WorkflowChatCard(
                    workflow: message.workflow!,
                    busy: _sending,
                    onConfirm: () => _confirmWorkflow(message.workflow!),
                    onCancel: () => _cancelWorkflow(message.workflow!),
                    onRewriteOriginal: () {
                      _send(_originalRewritePrompt);
                    },
                  );
                }
                if (message.agentSkillRun != null) {
                  return _AgentSkillChatCard(
                    run: message.agentSkillRun!,
                    task: message.agentSkillTask,
                    busy: _sending,
                    onConfirm: () => _confirmAgentSkill(message),
                    onOpenResult: () {
                      final task = message.agentSkillTask;
                      if (task != null) {
                        context.push('/result', extra: task);
                      }
                    },
                    onContinueEditing: () {
                      final task = message.agentSkillTask;
                      if (task != null) _prefillAgentSkillRefine(task);
                    },
                  );
                }
                return _MessageBubble(message: message);
              },
            ),
          ),
          if (_sending) const LinearProgressIndicator(minHeight: 2),
          _Composer(
            controller: _input,
            focusNode: _inputFocus,
            sending: _sending,
            onSend: _send,
          ),
        ],
      ),
    );
  }
}

enum _AssistantRole { user, assistant }

class _AssistantMessage {
  const _AssistantMessage({
    required this.role,
    required this.text,
    this.mock = false,
    this.workflow,
    this.agentSkillRun,
    this.agentSkillTask,
  });

  final _AssistantRole role;
  final String text;
  final bool mock;
  final CreatorAiWorkflow? workflow;
  final Map<String, dynamic>? agentSkillRun;
  final TaskModel? agentSkillTask;
}

class _AiGenerationSelection {
  const _AiGenerationSelection({
    required this.chatProviderId,
    required this.imageProviderId,
    required this.imageSkillId,
    required this.videoProviderId,
    required this.videoSkillId,
    required this.audioProviderId,
    required this.audioSkillId,
  });

  final int? chatProviderId;
  final int? imageProviderId;
  final int? imageSkillId;
  final int? videoProviderId;
  final int? videoSkillId;
  final int? audioProviderId;
  final int? audioSkillId;

  _AiGenerationSelection copyWith({
    Object? chatProviderId = _unset,
    Object? imageProviderId = _unset,
    Object? imageSkillId = _unset,
    Object? videoProviderId = _unset,
    Object? videoSkillId = _unset,
    Object? audioProviderId = _unset,
    Object? audioSkillId = _unset,
  }) {
    return _AiGenerationSelection(
      chatProviderId: identical(chatProviderId, _unset)
          ? this.chatProviderId
          : chatProviderId as int?,
      imageProviderId: identical(imageProviderId, _unset)
          ? this.imageProviderId
          : imageProviderId as int?,
      imageSkillId: identical(imageSkillId, _unset)
          ? this.imageSkillId
          : imageSkillId as int?,
      videoProviderId: identical(videoProviderId, _unset)
          ? this.videoProviderId
          : videoProviderId as int?,
      videoSkillId: identical(videoSkillId, _unset)
          ? this.videoSkillId
          : videoSkillId as int?,
      audioProviderId: identical(audioProviderId, _unset)
          ? this.audioProviderId
          : audioProviderId as int?,
      audioSkillId: identical(audioSkillId, _unset)
          ? this.audioSkillId
          : audioSkillId as int?,
    );
  }

  static const Object _unset = Object();
}

class _AgentSkillChatCard extends StatelessWidget {
  const _AgentSkillChatCard({
    required this.run,
    required this.task,
    required this.busy,
    required this.onConfirm,
    required this.onOpenResult,
    required this.onContinueEditing,
  });

  final Map<String, dynamic> run;
  final TaskModel? task;
  final bool busy;
  final VoidCallback onConfirm;
  final VoidCallback onOpenResult;
  final VoidCallback onContinueEditing;

  @override
  Widget build(BuildContext context) {
    final task = this.task;
    final plan = run['plan'] is Map
        ? Map<String, dynamic>.from(run['plan'] as Map)
        : <String, dynamic>{};
    final recommendations = (plan['recommendations'] as List? ?? const [])
        .whereType<Map>()
        .map((item) => Map<String, dynamic>.from(item))
        .toList();
    final trace = (run['toolTrace'] as List? ?? const [])
        .map((item) => item.toString())
        .toList();
    final first = recommendations.isEmpty ? null : recommendations.first;
    return Container(
      margin: const EdgeInsets.only(bottom: 12),
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: Colors.white.withValues(alpha: 0.92),
        borderRadius: BorderRadius.circular(AppSpacing.radiusMd),
        border: Border.all(color: AppColors.sage.withValues(alpha: 0.2)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(Icons.auto_fix_high_rounded, color: AppColors.gold),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  run['reply'] as String? ?? '技能方案已生成',
                  style: Theme.of(context).textTheme.titleSmall,
                ),
              ),
              if (run['mock'] == true)
                const Text(
                  'Mock',
                  style: TextStyle(fontSize: 10, color: AppColors.taupe),
                ),
            ],
          ),
          if (trace.isNotEmpty) ...[
            const SizedBox(height: 8),
            Text(
              '已调用：${trace.join(' → ')}',
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ],
          if (task == null && first != null) ...[
            const SizedBox(height: 12),
            Text(
              first['title'] as String? ?? '推荐方案',
              style: Theme.of(context).textTheme.titleSmall,
            ),
            const SizedBox(height: 5),
            Text(first['prompt'] as String? ?? ''),
            const SizedBox(height: 5),
            Text(
              '风格 ${first['styleName'] ?? first['styleCode'] ?? first['styleId'] ?? '自动'}'
              ' · 模型 ${first['modelName'] ?? first['providerConfigId'] ?? '自动'}',
              style: Theme.of(context).textTheme.bodySmall,
            ),
            if ((first['reason'] as String? ?? '').isNotEmpty) ...[
              const SizedBox(height: 5),
              Text(
                '理由：${first['reason']}',
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ],
            const SizedBox(height: 10),
            Align(
              alignment: Alignment.centerRight,
              child: FilledButton(
                onPressed: busy ? null : onConfirm,
                child: Text(busy ? '处理中…' : '确认并生成'),
              ),
            ),
          ],
          if (task != null)
            _AgentSkillTaskPanel(
              task: task,
              planTitle: first?['title'] as String?,
              busy: busy,
              onOpenResult: onOpenResult,
              onContinueEditing: onContinueEditing,
            ),
        ],
      ),
    );
  }
}

class _AgentSkillTaskPanel extends StatelessWidget {
  const _AgentSkillTaskPanel({
    required this.task,
    required this.planTitle,
    required this.busy,
    required this.onOpenResult,
    required this.onContinueEditing,
  });

  final TaskModel task;
  final String? planTitle;
  final bool busy;
  final VoidCallback onOpenResult;
  final VoidCallback onContinueEditing;

  @override
  Widget build(BuildContext context) {
    final color = switch (task.status) {
      TaskStatus.success => AppColors.sage,
      TaskStatus.failed => AppColors.statusFailed,
      TaskStatus.canceled => AppColors.taupe,
      _ => AppColors.gold,
    };
    final icon = switch (task.status) {
      TaskStatus.success => Icons.check_circle_rounded,
      TaskStatus.failed => Icons.error_rounded,
      TaskStatus.canceled => Icons.remove_circle_outline_rounded,
      _ => Icons.hourglass_top_rounded,
    };
    final hint = switch (task.status) {
      TaskStatus.success =>
        '结果已回到当前对话并设为参考，可直接说“基于这个生成视频”，或继续输入修改要求。',
      TaskStatus.failed => '可以直接在下方修改描述，再让助手继续处理。',
      TaskStatus.canceled => '任务已取消，可在下方重新描述需求。',
      _ => '任务已在后台执行，完成结果会直接更新在这里。',
    };
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const SizedBox(height: 12),
        Container(
          padding: const EdgeInsets.all(12),
          decoration: BoxDecoration(
            color: color.withValues(alpha: 0.07),
            borderRadius: BorderRadius.circular(AppSpacing.radiusMd),
            border: Border.all(color: color.withValues(alpha: 0.22)),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Icon(icon, color: color, size: 20),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          task.displayStatusLabel,
                          style: Theme.of(context).textTheme.titleSmall,
                        ),
                        if (planTitle != null && planTitle!.isNotEmpty)
                          Text(
                            '执行方案：$planTitle',
                            style: Theme.of(context).textTheme.bodySmall,
                          ),
                      ],
                    ),
                  ),
                  if (task.status.isActive)
                    const SizedBox(
                      width: 20,
                      height: 20,
                      child: CircularProgressIndicator(strokeWidth: 2),
                    ),
                  if (task.durationLabel != null)
                    Text(
                      task.durationLabel!,
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                ],
              ),
              if (task.status.isActive) ...[
                const SizedBox(height: 10),
                LinearProgressIndicator(
                  value: task.progress > 0 && task.progress < 100
                      ? task.progressRatio
                      : null,
                ),
                const SizedBox(height: 6),
                Text(
                  task.progress > 0 ? '当前进度 ${task.progress}%' : '正在排队执行',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              ],
              if (task.status == TaskStatus.success &&
                  task.displayImageUrl != null) ...[
                const SizedBox(height: 10),
                ClipRRect(
                  borderRadius: BorderRadius.circular(AppSpacing.radiusMd),
                  child: Image.network(
                    AppConfig.resolveAssetUrl(task.displayImageUrl!),
                    width: double.infinity,
                    height: 190,
                    fit: BoxFit.cover,
                    errorBuilder: (_, _, _) => const SizedBox(
                      height: 90,
                      child: Center(child: Text('结果预览失败，可查看完整结果')),
                    ),
                  ),
                ),
              ],
              if (task.status == TaskStatus.failed) ...[
                const SizedBox(height: 10),
                Text(
                  task.errorMsg ?? '任务生成失败',
                  style: const TextStyle(color: AppColors.statusFailed),
                ),
              ],
              const SizedBox(height: 8),
              Text(hint, style: Theme.of(context).textTheme.bodySmall),
              if (task.finished) ...[
                const SizedBox(height: 8),
                Wrap(
                  spacing: 8,
                  runSpacing: 6,
                  children: [
                    OutlinedButton.icon(
                      onPressed: busy ? null : onOpenResult,
                      icon: const Icon(Icons.open_in_new_rounded, size: 17),
                      label: const Text('查看完整结果'),
                    ),
                    TextButton.icon(
                      onPressed: busy ? null : onContinueEditing,
                      icon: const Icon(Icons.edit_outlined, size: 17),
                      label: Text(
                        task.status == TaskStatus.failed ? '修改后重试' : '继续修改',
                      ),
                    ),
                  ],
                ),
              ],
            ],
          ),
        ),
      ],
    );
  }
}

class _ConfigChip extends StatelessWidget {
  const _ConfigChip({
    required this.icon,
    required this.label,
    required this.onTap,
    this.active = false,
  });

  final IconData icon;
  final String label;
  final VoidCallback onTap;
  final bool active;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      borderRadius: BorderRadius.circular(999),
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 6),
        decoration: BoxDecoration(
          color: active
              ? AppColors.sage.withValues(alpha: 0.16)
              : Colors.white.withValues(alpha: 0.68),
          borderRadius: BorderRadius.circular(999),
          border: Border.all(
            color: active
                ? AppColors.sage.withValues(alpha: 0.42)
                : AppColors.sage.withValues(alpha: 0.14),
          ),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(icon, size: 13, color: AppColors.sage),
            const SizedBox(width: 4),
            ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 118),
              child: Text(
                label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(
                  color: AppColors.charcoal,
                  fontSize: 10.5,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _QuickPrompts extends StatelessWidget {
  const _QuickPrompts({required this.onTap});

  final ValueChanged<String> onTap;

  @override
  Widget build(BuildContext context) {
    const prompts = [
      '帮我把创作需求写得更专业',
      '用最近作品生成1秒视频，顺便查余额',
      '参考最近商单要求，做一张商品主图和一段配音',
      '查一下我最近的订单、作品和生成任务',
    ];
    return Padding(
      padding: const EdgeInsets.only(bottom: 14),
      child: Wrap(
        spacing: 8,
        runSpacing: 8,
        children: [
          for (final prompt in prompts)
            ActionChip(label: Text(prompt), onPressed: () => onTap(prompt)),
        ],
      ),
    );
  }
}

class _MessageBubble extends StatelessWidget {
  const _MessageBubble({required this.message});

  final _AssistantMessage message;

  @override
  Widget build(BuildContext context) {
    final isUser = message.role == _AssistantRole.user;
    return Align(
      alignment: isUser ? Alignment.centerRight : Alignment.centerLeft,
      child: Container(
        constraints: BoxConstraints(
          maxWidth: MediaQuery.sizeOf(context).width * 0.78,
        ),
        margin: const EdgeInsets.only(bottom: 10),
        padding: const EdgeInsets.fromLTRB(14, 11, 14, 11),
        decoration: BoxDecoration(
          color: isUser ? AppColors.sage : Colors.white.withValues(alpha: 0.9),
          borderRadius: BorderRadius.only(
            topLeft: const Radius.circular(17),
            topRight: const Radius.circular(17),
            bottomLeft: Radius.circular(isUser ? 17 : 5),
            bottomRight: Radius.circular(isUser ? 5 : 17),
          ),
          border: isUser
              ? null
              : Border.all(color: Colors.white.withValues(alpha: 0.9)),
          boxShadow: AppColors.shadowSoft,
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              message.text,
              style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                color: isUser ? Colors.white : AppColors.charcoal,
                height: 1.5,
              ),
            ),
            if (!isUser && message.mock) ...[
              const SizedBox(height: 6),
              const Text(
                'Mock AI',
                style: TextStyle(
                  color: AppColors.taupe,
                  fontSize: 10,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class _WorkflowChatCard extends StatelessWidget {
  const _WorkflowChatCard({
    required this.workflow,
    required this.busy,
    required this.onConfirm,
    required this.onCancel,
    required this.onRewriteOriginal,
  });

  final CreatorAiWorkflow workflow;
  final bool busy;
  final VoidCallback onConfirm;
  final VoidCallback onCancel;
  final VoidCallback onRewriteOriginal;

  @override
  Widget build(BuildContext context) {
    final errorText = workflow.errorMsg ?? '';
    final copyrightBlocked = errorText.toLowerCase().contains('copyright')
        || errorText.contains('版权');
    final wallet = workflow.walletSnapshot;
    final resources = <String>[
      if (workflow.imageProviderName != null)
        '图片：${workflow.imageProviderName}'
            '${workflow.imageSkillName == null ? '' : ' / ${workflow.imageSkillName}'}',
      if (workflow.videoProviderName != null)
        '视频：${workflow.videoProviderName}'
            '${workflow.videoSkillName == null ? '' : ' / ${workflow.videoSkillName}'}',
      if (workflow.audioProviderName != null)
        '音频：${workflow.audioProviderName}'
            '${workflow.audioSkillName == null ? '' : ' / ${workflow.audioSkillName}'}',
    ];
    return Container(
      margin: const EdgeInsets.only(bottom: 12),
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: Colors.white.withValues(alpha: 0.92),
        borderRadius: BorderRadius.circular(AppSpacing.radiusMd),
        border: Border.all(color: AppColors.sage.withValues(alpha: 0.22)),
        boxShadow: AppColors.shadowSoft,
      ),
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
                  workflow.title,
                  style: Theme.of(context).textTheme.titleSmall,
                ),
              ),
              Text(
                _statusLabel(workflow.status),
                style: Theme.of(context).textTheme.bodySmall?.copyWith(
                  color: workflow.status == 'FAILED'
                      ? AppColors.statusFailed
                      : AppColors.sage,
                ),
              ),
            ],
          ),
          const SizedBox(height: 5),
          Text(
            '预计 ${workflow.estimatedCredits} 算力',
            style: Theme.of(context).textTheme.bodySmall,
          ),
          if (resources.isNotEmpty) ...[
            const SizedBox(height: 7),
            Wrap(
              spacing: 6,
              runSpacing: 6,
              children: [
                for (final resource in resources)
                  Container(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 8,
                      vertical: 4,
                    ),
                    decoration: BoxDecoration(
                      color: AppColors.sage.withValues(alpha: 0.08),
                      borderRadius: BorderRadius.circular(999),
                    ),
                    child: Text(
                      resource,
                      style: const TextStyle(
                        color: AppColors.sage,
                        fontSize: 10,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
              ],
            ),
          ],
          const SizedBox(height: 10),
          for (final step in workflow.steps)
            Padding(
              padding: const EdgeInsets.only(bottom: 7),
              child: Row(
                children: [
                  Icon(_stepIcon(step), color: AppColors.sage, size: 17),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(
                      '${step.stepNo}. ${step.typeLabel}'
                      '${step.durationSeconds == null ? '' : ' · ${step.durationSeconds} 秒'}'
                      '${step.dependsOn.isEmpty ? '' : ' · 依赖 ${step.dependsOn.join(', ')}'}',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ),
                  Text(
                    _stepStatusLabel(step.status),
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ],
              ),
            ),
          if (!workflow.finished) ...[
            const SizedBox(height: 6),
            const LinearProgressIndicator(),
          ],
          if (wallet != null) ...[
            const SizedBox(height: 6),
            Text(
              '钱包：可提现 ¥${_fen(wallet['withdrawableFen'])} · 算力 ${wallet['credits'] ?? '—'}',
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ],
          if (workflow.errorMsg != null) ...[
            const SizedBox(height: 8),
            Text(
              workflow.errorMsg!,
              style: const TextStyle(color: AppColors.statusFailed),
            ),
          ],
          if (copyrightBlocked) ...[
            const SizedBox(height: 8),
            OutlinedButton.icon(
              onPressed: busy ? null : onRewriteOriginal,
              icon: const Icon(Icons.auto_fix_high_rounded, size: 17),
              label: const Text('改为原创角色重新规划'),
            ),
          ],
          if (workflow.succeeded) ...[
            const SizedBox(height: 10),
            if (workflow.imageResultUrl != null)
              ClipRRect(
                borderRadius: BorderRadius.circular(AppSpacing.radiusMd),
                child: Image.network(
                  AppConfig.resolveAssetUrl(workflow.imageResultUrl),
                  height: 180,
                  width: double.infinity,
                  fit: BoxFit.cover,
                  errorBuilder: (_, _, _) => const SizedBox(
                    height: 80,
                    child: Center(child: Text('图片预览失败')),
                  ),
                ),
              ),
            if (workflow.audioResultUrl != null) ...[
              const SizedBox(height: 8),
              SelectableText(
                '音频：${AppConfig.resolveAssetUrl(workflow.audioResultUrl)}',
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ],
            if (workflow.videoResultUrl != null) ...[
              const SizedBox(height: 12),
              Text(
                '生成视频',
                style: Theme.of(context).textTheme.titleSmall,
              ),
              const SizedBox(height: 7),
              _InlineVideoResult(
                url: AppConfig.resolveAssetUrl(workflow.videoResultUrl!),
              ),
            ],
          ],
          if (workflow.waitingConfirmation) ...[
            const SizedBox(height: 10),
            Row(
              children: [
                Expanded(
                  child: OutlinedButton(
                    onPressed: busy ? null : onCancel,
                    child: const Text('取消'),
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  flex: 2,
                  child: FilledButton(
                    onPressed: busy ? null : onConfirm,
                    child: const Text('确认执行'),
                  ),
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }
}

class _InlineVideoResult extends StatefulWidget {
  const _InlineVideoResult({required this.url});

  final String url;

  @override
  State<_InlineVideoResult> createState() => _InlineVideoResultState();
}

class _InlineVideoResultState extends State<_InlineVideoResult> {
  VideoPlayerController? _controller;
  bool _loading = true;
  bool _playing = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(covariant _InlineVideoResult oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.url != widget.url) {
      _controller?.dispose();
      _controller = null;
      _load();
    }
  }

  Future<void> _load() async {
    final controller = VideoPlayerController.networkUrl(Uri.parse(widget.url));
    _controller = controller;
    if (mounted) {
      setState(() {
        _loading = true;
        _playing = false;
        _error = null;
      });
    }
    try {
      await controller.initialize();
      await controller.setLooping(true);
      if (!mounted || _controller != controller) {
        await controller.dispose();
        return;
      }
      setState(() => _loading = false);
    } catch (_) {
      if (!mounted || _controller != controller) {
        await controller.dispose();
        return;
      }
      setState(() {
        _loading = false;
        _error = '视频预览加载失败';
      });
    }
  }

  Future<void> _togglePlayback() async {
    final controller = _controller;
    if (controller == null || !controller.value.isInitialized) return;
    if (controller.value.isPlaying) {
      await controller.pause();
      if (mounted) setState(() => _playing = false);
      return;
    }
    if (controller.value.position >= controller.value.duration) {
      await controller.seekTo(Duration.zero);
    }
    await controller.play();
    if (mounted) setState(() => _playing = true);
  }

  @override
  void dispose() {
    _controller?.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final controller = _controller;
    return ClipRRect(
      borderRadius: BorderRadius.circular(AppSpacing.radiusMd),
      child: Container(
        height: 220,
        width: double.infinity,
        color: const Color(0xFF151412),
        child: _loading
            ? const Center(
                child: CircularProgressIndicator(
                  strokeWidth: 2.2,
                  color: Colors.white,
                ),
              )
            : _error != null || controller == null || !controller.value.isInitialized
                ? Padding(
                    padding: const EdgeInsets.all(18),
                    child: Column(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        const Icon(
                          Icons.broken_image_outlined,
                          color: Colors.white70,
                          size: 32,
                        ),
                        const SizedBox(height: 8),
                        Text(
                          _error ?? '视频暂不可预览',
                          style: const TextStyle(color: Colors.white70),
                        ),
                      ],
                    ),
                  )
                : GestureDetector(
                    behavior: HitTestBehavior.opaque,
                    onTap: _togglePlayback,
                    child: Stack(
                      fit: StackFit.expand,
                      children: [
                        Center(
                          child: AspectRatio(
                            aspectRatio: controller.value.aspectRatio > 0
                                ? controller.value.aspectRatio
                                : 16 / 9,
                            child: VideoPlayer(controller),
                          ),
                        ),
                        if (!_playing)
                          Center(
                            child: Container(
                              width: 52,
                              height: 52,
                              decoration: BoxDecoration(
                                color: Colors.black.withValues(alpha: 0.5),
                                shape: BoxShape.circle,
                              ),
                              child: const Icon(
                                Icons.play_arrow_rounded,
                                color: Colors.white,
                                size: 34,
                              ),
                            ),
                          ),
                        Positioned(
                          left: 0,
                          right: 0,
                          bottom: 0,
                          child: VideoProgressIndicator(
                            controller,
                            allowScrubbing: true,
                            colors: const VideoProgressColors(
                              playedColor: AppColors.sage,
                              bufferedColor: Colors.white38,
                              backgroundColor: Colors.white24,
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
      ),
    );
  }
}

IconData _stepIcon(CreatorAiWorkflowStep step) => switch (step.type) {
  'CREATE_IMAGE' => Icons.image_outlined,
  'CREATE_VIDEO' => Icons.movie_outlined,
  'CREATE_AUDIO' => Icons.graphic_eq_rounded,
  'QUERY_WALLET' => Icons.account_balance_wallet_outlined,
  'QUERY_ORDER' => Icons.receipt_long_outlined,
  'QUERY_TASK' => Icons.task_alt_outlined,
  'SELECT_RECENT_WORK' => Icons.collections_outlined,
  _ => Icons.circle_outlined,
};

String _statusLabel(String status) => switch (status) {
  'WAITING_CONFIRMATION' => '等待确认',
  'RUNNING' => '执行中',
  'WAITING_TASK' => '任务执行中',
  'SUCCEEDED' => '已完成',
  'FAILED' => '失败',
  'CANCELED' => '已取消',
  _ => status,
};

String _stepStatusLabel(String status) => switch (status) {
  'PENDING' => '等待中',
  'RUNNING' => '执行中',
  'SUCCESS' => '已完成',
  'FAILED' => '失败',
  'SKIPPED' => '已跳过',
  _ => status,
};

String _fen(Object? value) {
  final fen = (value as num?)?.toInt() ?? 0;
  return (fen / 100).toStringAsFixed(2);
}

class _Composer extends StatelessWidget {
  const _Composer({
    required this.controller,
    required this.focusNode,
    required this.sending,
    required this.onSend,
  });

  final TextEditingController controller;
  final FocusNode focusNode;
  final bool sending;
  final ValueChanged<String> onSend;

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      top: false,
      child: Container(
        padding: const EdgeInsets.fromLTRB(16, 10, 16, 10),
        decoration: BoxDecoration(
          color: Colors.white.withValues(alpha: 0.9),
          border: Border(
            top: BorderSide(color: Colors.white.withValues(alpha: 0.9)),
          ),
        ),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            Expanded(
              child: TextField(
                controller: controller,
                focusNode: focusNode,
                minLines: 1,
                maxLines: 4,
                maxLength: 4000,
                textInputAction: TextInputAction.send,
                onSubmitted: sending ? null : onSend,
                decoration: const InputDecoration(
                  hintText: '告诉 AI 你想创作什么…',
                  counterText: '',
                ),
              ),
            ),
            const SizedBox(width: 8),
            IconButton.filled(
              onPressed: sending ? null : () => onSend(controller.text),
              icon: sending
                  ? const SizedBox(
                      width: 18,
                      height: 18,
                      child: CircularProgressIndicator(strokeWidth: 2),
                    )
                  : const Icon(Icons.arrow_upward_rounded),
            ),
          ],
        ),
      ),
    );
  }
}
