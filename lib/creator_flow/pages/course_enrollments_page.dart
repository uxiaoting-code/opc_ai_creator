import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:provider/provider.dart';

import '../../core/network/api_exception.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../data/creator_course_repository.dart';
import '../models/creator_course.dart';
import '../widgets/creator_widgets.dart';

class CourseEnrollmentsPage extends StatefulWidget {
  const CourseEnrollmentsPage({super.key});

  @override
  State<CourseEnrollmentsPage> createState() => _CourseEnrollmentsPageState();
}

class _CourseEnrollmentsPageState extends State<CourseEnrollmentsPage> {
  List<CreatorCourseEnrollment> _items = const [];
  bool _loading = true;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    if (!mounted) return;
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final items = await context.read<CreatorCourseRepository>().fetchEnrollments();
      if (mounted) setState(() => _items = items);
    } on ApiException catch (error) {
      if (mounted) setState(() => _error = error.message);
    } catch (error) {
      if (mounted) setState(() => _error = '报名记录加载失败');
      debugPrint('CourseEnrollmentsPage load failed: $error');
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _open(int id) async {
    await context.push('/course-enrollment/$id');
    if (mounted) _load();
  }

  @override
  Widget build(BuildContext context) {
    return CreatorScreen(
      title: '我的报名',
      onBack: () => context.pop(),
      padding: EdgeInsets.zero,
      child: RefreshIndicator(
        onRefresh: _load,
        child: _buildBody(context),
      ),
    );
  }

  Widget _buildBody(BuildContext context) {
    if (_loading && _items.isEmpty) {
      return const Center(child: CircularProgressIndicator());
    }
    final list = ListView(
      padding: const EdgeInsets.fromLTRB(20, 12, 20, 30),
      children: [
        if (_error != null)
          GlassPanel(
            child: Column(
              children: [
                Text(_error!, textAlign: TextAlign.center),
                const SizedBox(height: 10),
                OutlinedButton(onPressed: _load, child: const Text('重新加载')),
              ],
            ),
          )
        else if (_items.isEmpty)
          GlassPanel(
            child: Column(
              children: [
                const Icon(Icons.confirmation_number_outlined,
                    color: AppColors.sage, size: 40),
                const SizedBox(height: 10),
                const Text('你还没有报名课程'),
                const SizedBox(height: 12),
                FilledButton(
                  onPressed: () => context.go('/course'),
                  child: const Text('去课程中心'),
                ),
              ],
            ),
          )
        else
          ..._items.map(
            (item) => Padding(
              padding: const EdgeInsets.only(bottom: 12),
              child: _EnrollmentCard(
                item: item,
                onTap: () => _open(item.id),
              ),
            ),
          ),
      ],
    );
    return list;
  }
}

class _EnrollmentCard extends StatelessWidget {
  const _EnrollmentCard({required this.item, required this.onTap});

  final CreatorCourseEnrollment item;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final date = item.sessionStartAt == null
        ? null
        : DateFormat('M月d日 HH:mm').format(item.sessionStartAt!.toLocal());
    return GlassPanel(
      onTap: onTap,
      padding: const EdgeInsets.all(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  item.courseTitle,
                  style: Theme.of(context).textTheme.titleMedium,
                ),
              ),
              CreatorTag(
                label: item.statusLabel,
                color: AppColors.sage,
                icon: Icons.check_circle_rounded,
              ),
            ],
          ),
          const SizedBox(height: 8),
          Text(
            item.isOffline
                ? '${item.sessionCity ?? ''} · ${item.sessionTerm ?? ''}${date == null ? '' : ' · $date'}'
                : '${item.courseTypeLabel} · 凭证码 ${item.enrollmentNo}',
            style: Theme.of(context).textTheme.bodySmall,
          ),
          if (item.isOffline) ...[
            const SizedBox(height: 4),
            Text(
              item.checkedIn
                  ? '已签到：${item.checkedInAt == null ? '' : DateFormat('M月d日 HH:mm').format(item.checkedInAt!.toLocal())}'
                  : '尚未签到，点击查看凭证码',
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ],
          if (item.hasAssessment) ...[
            const SizedBox(height: 8),
            Text(
              '考核成绩：${item.score} 分 · ${item.passed == true ? '通过' : '未通过'}',
              style: const TextStyle(
                color: AppColors.sage,
                fontWeight: FontWeight.w700,
              ),
            ),
          ],
          const SizedBox(height: 10),
          Row(
            children: [
              Expanded(
                child: ClipRRect(
                  borderRadius: BorderRadius.circular(AppSpacing.radiusPill),
                  child: LinearProgressIndicator(
                    value: item.progress,
                    minHeight: 6,
                    backgroundColor: AppColors.sageTint,
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Text('${item.progressPercent}%',
                  style: Theme.of(context).textTheme.bodySmall),
              const SizedBox(width: 4),
              const Icon(Icons.chevron_right_rounded, color: AppColors.taupe),
            ],
          ),
        ],
      ),
    );
  }
}
