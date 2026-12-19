import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:provider/provider.dart';

import '../../core/network/api_exception.dart';
import '../../core/config/app_config.dart';
import '../../core/theme/app_colors.dart';
import '../data/creator_access_token_repository.dart';
import '../models/creator_access_token.dart';
import '../widgets/creator_widgets.dart';

class CreatorAccessTokensPage extends StatefulWidget {
  const CreatorAccessTokensPage({super.key});

  @override
  State<CreatorAccessTokensPage> createState() =>
      _CreatorAccessTokensPageState();
}

class _CreatorAccessTokensPageState extends State<CreatorAccessTokensPage> {
  List<CreatorAccessToken> _tokens = const [];
  bool _loading = true;
  bool _creating = false;

  CreatorAccessTokenRepository get _repo =>
      context.read<CreatorAccessTokenRepository>();

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      final tokens = await _repo.list();
      if (mounted) setState(() => _tokens = tokens);
    } on ApiException catch (e) {
      if (mounted) _toast(e.message);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _create() async {
    final controller = TextEditingController();
    int days = 90;
    final name = await showDialog<String>(
      context: context,
      builder: (dialogContext) => StatefulBuilder(
        builder: (context, setDialogState) => AlertDialog(
          title: const Text('创建只读 MCP 令牌'),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              TextField(
                controller: controller,
                maxLength: 100,
                decoration: const InputDecoration(
                  labelText: '令牌名称',
                  hintText: '如：Cursor 桌面客户端',
                ),
              ),
              DropdownButtonFormField<int>(
                initialValue: days,
                decoration: const InputDecoration(labelText: '有效期'),
                items: const [
                  DropdownMenuItem(value: 30, child: Text('30 天')),
                  DropdownMenuItem(value: 90, child: Text('90 天')),
                  DropdownMenuItem(value: 365, child: Text('365 天')),
                ],
                onChanged: (value) =>
                    setDialogState(() => days = value ?? 90),
              ),
              const SizedBox(height: 10),
              const Text(
                '只授予订单、任务、线路、模型和作品的只读权限。',
                style: TextStyle(fontSize: 12),
              ),
            ],
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(dialogContext),
              child: const Text('取消'),
            ),
            FilledButton(
              onPressed: () => Navigator.pop(
                dialogContext,
                controller.text.trim(),
              ),
              child: const Text('创建'),
            ),
          ],
        ),
      ),
    );
    controller.dispose();
    if (name == null || name.isEmpty || _creating) return;
    setState(() => _creating = true);
    try {
      final created = await _repo.create(name: name, expiresInDays: days);
      if (!mounted) return;
      await _showCreated(created);
      await _load();
    } on ApiException catch (e) {
      if (mounted) _toast(e.message);
    } finally {
      if (mounted) setState(() => _creating = false);
    }
  }

  Future<void> _showCreated(CreatorAccessTokenCreated created) {
    return showDialog<void>(
      context: context,
      barrierDismissible: false,
      builder: (dialogContext) => AlertDialog(
        title: const Text('令牌已创建'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text('明文只显示这一次，请立即复制并妥善保存：'),
            const SizedBox(height: 12),
            SelectableText(
              created.token,
              style: const TextStyle(
                fontFamily: 'monospace',
                fontWeight: FontWeight.w700,
              ),
            ),
            const SizedBox(height: 12),
            Text('到期时间：${created.expiresAt}'),
          ],
        ),
        actions: [
          TextButton(
            onPressed: () async {
              await Clipboard.setData(ClipboardData(text: created.token));
              if (dialogContext.mounted) {
                ScaffoldMessenger.of(dialogContext).showSnackBar(
                  const SnackBar(content: Text('令牌已复制')),
                );
              }
            },
            child: const Text('复制令牌'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialogContext),
            child: const Text('我已保存'),
          ),
        ],
      ),
    );
  }

  Future<void> _revoke(CreatorAccessToken token) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('吊销访问令牌？'),
        content: Text('吊销「${token.name}」后，使用它的外部 MCP App 会立即失去访问权限。'),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('取消'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('确认吊销'),
          ),
        ],
      ),
    );
    if (ok != true) return;
    try {
      await _repo.revoke(token.id);
      if (mounted) _toast('访问令牌已吊销');
      await _load();
    } on ApiException catch (e) {
      if (mounted) _toast(e.message);
    }
  }

  void _toast(String message) {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
  }

  @override
  Widget build(BuildContext context) {
    final mcpUrl = '${AppConfig.host}/mcp';
    return CreatorScreen(
      title: '开发者接入',
      onBack: () => Navigator.of(context).pop(),
      child: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 18, 20, 28),
          children: [
            const Text(
              '为 Claude、Cursor 或其他 MCP Client 创建只读访问令牌。'
              '令牌只能访问你自己的订单、线路、任务和作品，不能接单、扣费或修改数据。',
              style: TextStyle(height: 1.55),
            ),
            const SizedBox(height: 12),
            Container(
              padding: const EdgeInsets.all(14),
              decoration: BoxDecoration(
                color: AppColors.sage.withValues(alpha: 0.08),
                borderRadius: BorderRadius.circular(14),
              ),
              child: SelectableText(
                'MCP Server 地址：\n$mcpUrl\n\n'
                'Header：Authorization: Bearer <你的令牌>',
                style: const TextStyle(fontFamily: 'monospace', fontSize: 12),
              ),
            ),
            const SizedBox(height: 16),
            FilledButton.icon(
              onPressed: _creating ? null : _create,
              icon: const Icon(Icons.add_rounded),
              label: Text(_creating ? '创建中…' : '创建只读访问令牌'),
            ),
            const SizedBox(height: 18),
            if (_loading)
              const Center(child: Padding(
                padding: EdgeInsets.all(24),
                child: CircularProgressIndicator(),
              ))
            else if (_tokens.isEmpty)
              const Center(child: Padding(
                padding: EdgeInsets.all(24),
                child: Text('还没有访问令牌'),
              ))
            else
              ..._tokens.map((token) => Card(
                    child: ListTile(
                      title: Text(token.name),
                      subtitle: Text(
                        '${token.tokenPrefix}…\n'
                        '${token.active ? '有效' : '已失效'} · 到期 ${token.expiresAt}'
                        '${token.lastUsedAt == null ? '' : '\n最近使用 ${token.lastUsedAt}'}',
                      ),
                      isThreeLine: true,
                      trailing: token.active
                          ? TextButton(
                              onPressed: () => _revoke(token),
                              child: const Text('吊销'),
                            )
                          : const Text('已失效'),
                    ),
                  )),
          ],
        ),
      ),
    );
  }
}
