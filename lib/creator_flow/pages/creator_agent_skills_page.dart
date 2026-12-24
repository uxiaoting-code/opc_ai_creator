import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';

import '../../core/network/api_exception.dart';
import '../../core/theme/app_colors.dart';
import '../../data/models/task_model.dart';
import '../creator_flow_provider.dart';
import '../data/creator_agent_skill_repository.dart';
import '../widgets/creator_widgets.dart';

class CreatorAgentSkillsPage extends StatefulWidget {
  const CreatorAgentSkillsPage({super.key});

  @override
  State<CreatorAgentSkillsPage> createState() => _CreatorAgentSkillsPageState();
}

class _CreatorAgentSkillsPageState extends State<CreatorAgentSkillsPage> {
  final _message = TextEditingController();
  List<Map<String, dynamic>> _skills = const [];
  Map<String, dynamic>? _selected;
  Map<String, dynamic>? _result;
  bool _loading = true;
  bool _running = false;
  int? _confirming;

  CreatorAgentSkillRepository get _repo =>
      context.read<CreatorAgentSkillRepository>();

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _message.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final skills = await _repo.list();
      if (!mounted) return;
      setState(() {
        _skills = skills;
        if (_selected == null && skills.isNotEmpty) _selected = skills.first;
      });
    } on ApiException catch (e) {
      if (mounted) _toast(e.message);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _runSkill() async {
    final skill = _selected;
    final message = _message.text.trim();
    if (skill == null) return _toast('请先选择 AI 技能');
    if (message.isEmpty) return _toast('请输入任务内容');
    setState(() {
      _running = true;
      _result = null;
    });
    try {
      final work = context.read<CreatorFlowProvider>().workContext;
      final orderId = work?.canGenerate == true ? work?.order?.id : null;
      final result = await _repo.run(
        code: skill['code'] as String,
        message: message,
        orderId: orderId,
      );
      if (!mounted) return;
      setState(() => _result = result);
    } on ApiException catch (e) {
      if (mounted) _toast(e.message);
    } finally {
      if (mounted) setState(() => _running = false);
    }
  }

  Future<void> _confirm(Map<String, dynamic> item) async {
    final run = _result;
    if (run == null || _confirming != null) return;
    final styleId = (item['styleId'] as num?)?.toInt();
    final modelId = (item['providerConfigId'] as num?)?.toInt();
    if (styleId == null || modelId == null) {
      _toast('方案缺少可用风格或模型');
      return;
    }
    setState(() => _confirming = styleId);
    try {
      final raw = await _repo.confirm(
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
      context.push('/result', extra: task);
    } on ApiException catch (e) {
      if (mounted) _toast(e.message);
    } finally {
      if (mounted) setState(() => _confirming = null);
    }
  }

  void _toast(String message) {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
  }

  @override
  Widget build(BuildContext context) {
    final plan = _result?['plan'] is Map
        ? Map<String, dynamic>.from(_result!['plan'] as Map)
        : null;
    final recommendations = (plan?['recommendations'] as List? ?? const [])
        .whereType<Map>()
        .map((item) => Map<String, dynamic>.from(item))
        .toList();
    final trace = (_result?['toolTrace'] as List? ?? const [])
        .map((item) => item.toString())
        .toList();
    return CreatorScreen(
      title: 'AI 技能',
      onBack: () => Navigator.of(context).pop(),
      child: ListView(
        padding: const EdgeInsets.fromLTRB(20, 16, 20, 28),
        children: [
          const Text(
            '技能是一套完整任务方法：读取订单、选择创作风格和模型、生成方案，'
            '只有你确认后才会创建生成任务。',
            style: TextStyle(height: 1.5),
          ),
          const SizedBox(height: 14),
          if (_loading)
            const Center(child: CircularProgressIndicator())
          else
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: _skills.map((skill) {
                final selected = _selected?['code'] == skill['code'];
                return ChoiceChip(
                  selected: selected,
                  onSelected: (_) => setState(() {
                    _selected = skill;
                    _result = null;
                  }),
                  avatar: Text(skill['icon'] as String? ?? '✨'),
                  label: Text(skill['name'] as String? ?? 'AI 技能'),
                );
              }).toList(),
            ),
          if (_selected != null) ...[
            const SizedBox(height: 12),
            Text(
              _selected!['description'] as String? ?? '',
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ],
          const SizedBox(height: 14),
          TextField(
            controller: _message,
            minLines: 3,
            maxLines: 6,
            maxLength: 2000,
            decoration: const InputDecoration(
              labelText: '告诉技能你想完成什么',
              hintText: '例如：根据当前订单，给我一套适合短视频推广的商品主图方案',
              alignLabelWithHint: true,
            ),
          ),
          const SizedBox(height: 8),
          FilledButton.icon(
            onPressed: _running ? null : _runSkill,
            icon: _running
                ? const SizedBox(
                    width: 18,
                    height: 18,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  )
                : const Icon(Icons.auto_awesome_rounded),
            label: Text(_running ? '技能运行中…' : '运行技能'),
          ),
          if (_result != null) ...[
            const SizedBox(height: 18),
            Container(
              padding: const EdgeInsets.all(14),
              decoration: BoxDecoration(
                color: AppColors.sage.withValues(alpha: 0.08),
                borderRadius: BorderRadius.circular(14),
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    _result!['reply'] as String? ?? '方案已生成',
                    style: Theme.of(context).textTheme.titleSmall,
                  ),
                  if (_result!['mock'] == true)
                    const Padding(
                      padding: EdgeInsets.only(top: 4),
                      child: Text(
                        '当前为 Mock 模型演示，确认流程与真实运行一致。',
                        style: TextStyle(fontSize: 11),
                      ),
                    ),
                  if (trace.isNotEmpty) ...[
                    const SizedBox(height: 10),
                    Text(
                      '工具调用轨迹',
                      style: Theme.of(context).textTheme.labelMedium,
                    ),
                    const SizedBox(height: 6),
                    Wrap(
                      spacing: 6,
                      runSpacing: 6,
                      children: trace
                          .map((name) => Chip(
                                visualDensity: VisualDensity.compact,
                                label: Text(name, style: const TextStyle(fontSize: 11)),
                              ))
                          .toList(),
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(height: 10),
            ...recommendations.map((item) => Card(
                  child: Padding(
                    padding: const EdgeInsets.all(14),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          item['title'] as String? ?? '创作方案',
                          style: Theme.of(context).textTheme.titleSmall,
                        ),
                        const SizedBox(height: 6),
                        Text(item['prompt'] as String? ?? ''),
                        const SizedBox(height: 6),
                        Text(
                          '风格：${item['styleName'] ?? item['styleCode'] ?? item['styleId'] ?? '自动'}'
                          ' · 模型：${item['modelName'] ?? item['providerConfigId'] ?? '自动'}',
                          style: Theme.of(context).textTheme.bodySmall,
                        ),
                        if (item['params'] is Map &&
                            (item['params'] as Map).isNotEmpty)
                          Text(
                            '参数：${item['params']}',
                            style: Theme.of(context).textTheme.bodySmall,
                          ),
                        if ((item['reason'] as String? ?? '').isNotEmpty) ...[
                          const SizedBox(height: 6),
                          Text(
                            '理由：${item['reason']}',
                            style: Theme.of(context).textTheme.bodySmall,
                          ),
                        ],
                        const SizedBox(height: 10),
                        Align(
                          alignment: Alignment.centerRight,
                          child: FilledButton(
                            onPressed: _confirming == null
                                ? () => _confirm(item)
                                : null,
                            child: Text(
                              _confirming ==
                                      (item['styleId'] as num?)?.toInt()
                                  ? '创建中…'
                                  : '确认并生成',
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                )),
          ],
        ],
      ),
    );
  }
}
