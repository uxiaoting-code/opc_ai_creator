import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:provider/provider.dart';
import 'package:qr_flutter/qr_flutter.dart';

import '../../core/network/api_exception.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../data/creator_course_repository.dart';
import '../models/creator_course.dart';
import '../widgets/creator_widgets.dart';

class CourseEnrollmentDetailPage extends StatefulWidget {
  const CourseEnrollmentDetailPage({super.key, required this.enrollmentId});

  final int enrollmentId;

  @override
  State<CourseEnrollmentDetailPage> createState() =>
      _CourseEnrollmentDetailPageState();
}

class _CourseEnrollmentDetailPageState
    extends State<CourseEnrollmentDetailPage> {
  CreatorCourseEnrollment? _enrollment;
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
      final data = await context
          .read<CreatorCourseRepository>()
          .fetchEnrollment(widget.enrollmentId);
      if (mounted) setState(() => _enrollment = data);
    } on ApiException catch (error) {
      if (mounted) setState(() => _error = error.message);
    } catch (error) {
      if (mounted) setState(() => _error = '报名凭证加载失败');
      debugPrint('CourseEnrollmentDetailPage load failed: $error');
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _continueLearning() async {
    final item = _enrollment;
    if (item == null || item.nextLessonId == null) return;
    await context.push('/course-lesson/${item.courseId}/${item.nextLessonId}');
    if (mounted) _load();
  }

  @override
  Widget build(BuildContext context) {
    return CreatorScreen(
      title: '报名凭证',
      onBack: () => context.pop(),
      padding: EdgeInsets.zero,
      child: RefreshIndicator(
        onRefresh: _load,
        child: _buildBody(context),
      ),
    );
  }

  Widget _buildBody(BuildContext context) {
    if (_loading && _enrollment == null) {
      return const Center(child: CircularProgressIndicator());
    }
    if (_error != null && _enrollment == null) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(_error!, textAlign: TextAlign.center),
              const SizedBox(height: 12),
              OutlinedButton(onPressed: _load, child: const Text('重新加载')),
            ],
          ),
        ),
      );
    }
    final item = _enrollment!;
    return ListView(
      padding: const EdgeInsets.fromLTRB(20, 12, 20, 30),
      children: [
        _CredentialCard(item: item),
        const SizedBox(height: 16),
        _ProgressCard(item: item),
        const SizedBox(height: 16),
        _AttendanceCard(item: item),
        const SizedBox(height: 16),
        _AssessmentCard(item: item),
        const SizedBox(height: 18),
        if (item.nextLessonId != null)
          FilledButton.icon(
            onPressed: _continueLearning,
            icon: const Icon(Icons.play_arrow_rounded),
            label: Text(item.progressPercent > 0 ? '继续学习' : '开始学习'),
          ),
      ],
    );
  }
}

class _CredentialCard extends StatelessWidget {
  const _CredentialCard({required this.item});

  final CreatorCourseEnrollment item;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Container(
      padding: const EdgeInsets.all(20),
      decoration: BoxDecoration(
        color: Colors.white.withValues(alpha: 0.86),
        borderRadius: BorderRadius.circular(AppSpacing.radiusHero),
        border: Border.all(color: AppColors.sage.withValues(alpha: 0.24)),
        boxShadow: AppColors.shadowButton,
      ),
      child: Column(
        children: [
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(item.courseTypeLabel,
                        style: theme.textTheme.bodySmall),
                    const SizedBox(height: 4),
                    Text(item.courseTitle,
                        style: theme.textTheme.titleLarge),
                  ],
                ),
              ),
              CreatorTag(
                label: item.statusLabel,
                color: AppColors.sage,
                icon: Icons.check_circle_rounded,
              ),
            ],
          ),
          if (item.isOffline) ...[
            const SizedBox(height: 16),
            Container(
              padding: const EdgeInsets.all(10),
              decoration: BoxDecoration(
                color: Colors.white,
                borderRadius: BorderRadius.circular(16),
              ),
              child: QrImageView(
                data: item.enrollmentNo,
                version: QrVersions.auto,
                size: 170,
                backgroundColor: Colors.white,
                eyeStyle: const QrEyeStyle(
                  eyeShape: QrEyeShape.square,
                  color: Colors.black,
                ),
                dataModuleStyle: const QrDataModuleStyle(
                  dataModuleShape: QrDataModuleShape.square,
                  color: Colors.black,
                ),
              ),
            ),
            const SizedBox(height: 8),
            const Text(
              '请向管理员出示此二维码或凭证码完成签到',
              style: TextStyle(fontSize: 12, color: AppColors.taupe),
            ),
          ],
          const SizedBox(height: 14),
          SelectableText(
            item.enrollmentNo,
            style: const TextStyle(
              fontFamily: 'monospace',
              fontSize: 20,
              fontWeight: FontWeight.w700,
              letterSpacing: 1.2,
            ),
          ),
          if (item.isOffline) ...[
            const SizedBox(height: 14),
            Divider(color: AppColors.taupe.withValues(alpha: 0.15)),
            const SizedBox(height: 8),
            _InfoRow(
              label: '场次',
              value: '${item.sessionCity ?? ''} · ${item.sessionTerm ?? ''}',
            ),
            _InfoRow(
              label: '时间',
              value: _range(item.sessionStartAt, item.sessionEndAt),
            ),
            _InfoRow(label: '地点', value: item.sessionAddress ?? ''),
          ] else ...[
            const SizedBox(height: 8),
            const Text(
              '线上课程已解锁，可直接进入课时学习。',
              style: TextStyle(fontSize: 12, color: AppColors.taupe),
            ),
          ],
        ],
      ),
    );
  }

  static String _range(DateTime? start, DateTime? end) {
    if (start == null) return '时间待定';
    final f = DateFormat('M月d日 HH:mm');
    if (end == null) return f.format(start.toLocal());
    return '${f.format(start.toLocal())} - ${f.format(end.toLocal())}';
  }
}

class _InfoRow extends StatelessWidget {
  const _InfoRow({required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    if (value.trim().isEmpty) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(bottom: 6),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 48,
            child: Text(
              label,
              style: const TextStyle(
                fontSize: 12,
                color: AppColors.taupe,
                fontWeight: FontWeight.w600,
              ),
            ),
          ),
          Expanded(
            child: Text(value, style: const TextStyle(fontSize: 12.5)),
          ),
        ],
      ),
    );
  }
}

class _ProgressCard extends StatelessWidget {
  const _ProgressCard({required this.item});

  final CreatorCourseEnrollment item;

  @override
  Widget build(BuildContext context) {
    return GlassPanel(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Expanded(
                child: Text('学习进度',
                    style: TextStyle(fontWeight: FontWeight.w700)),
              ),
              Text('${item.progressPercent}%',
                  style: const TextStyle(
                    color: AppColors.sage,
                    fontWeight: FontWeight.w700,
                  )),
            ],
          ),
          const SizedBox(height: 10),
          ClipRRect(
            borderRadius: BorderRadius.circular(AppSpacing.radiusPill),
            child: LinearProgressIndicator(
              value: item.progress,
              minHeight: 8,
              backgroundColor: AppColors.sageTint,
            ),
          ),
          const SizedBox(height: 8),
          Text(
            item.enrolledAt == null
                ? ''
                : '报名时间：${DateFormat('yyyy-MM-dd HH:mm').format(item.enrolledAt!.toLocal())}',
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ],
      ),
    );
  }
}

class _AttendanceCard extends StatelessWidget {
  const _AttendanceCard({required this.item});

  final CreatorCourseEnrollment item;

  @override
  Widget build(BuildContext context) {
    if (!item.isOffline) {
      return const SizedBox.shrink();
    }
    return GlassPanel(
      child: Row(
        children: [
          Icon(
            item.checkedIn
                ? Icons.verified_rounded
                : Icons.qr_code_scanner_rounded,
            color: item.checkedIn ? AppColors.sage : AppColors.taupe,
            size: 28,
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  item.checkedIn ? '已完成签到' : '尚未签到',
                  style: const TextStyle(fontWeight: FontWeight.w700),
                ),
                const SizedBox(height: 3),
                Text(
                  item.checkedIn && item.checkedInAt != null
                      ? '签到时间：${DateFormat('M月d日 HH:mm').format(item.checkedInAt!.toLocal())}'
                      : '请在培训现场向管理员出示上方凭证码',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _AssessmentCard extends StatelessWidget {
  const _AssessmentCard({required this.item});

  final CreatorCourseEnrollment item;

  @override
  Widget build(BuildContext context) {
    if (!item.hasAssessment) {
      return GlassPanel(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text('考核结果',
                style: TextStyle(fontWeight: FontWeight.w700)),
            const SizedBox(height: 6),
            Text(
              item.isOffline
                  ? '完成签到后，由管理员录入考核成绩和评语。'
                  : '课程学习完成后，由管理员录入考核成绩和评语。',
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ],
        ),
      );
    }
    final passed = item.passed == true;
    return GlassPanel(
      backgroundColor:
          (passed ? AppColors.sage : AppColors.statusFailed).withValues(alpha: 0.07),
      borderColor:
          (passed ? AppColors.sage : AppColors.statusFailed).withValues(alpha: 0.22),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(
                passed ? Icons.emoji_events_rounded : Icons.info_outline_rounded,
                color: passed ? AppColors.sage : AppColors.statusFailed,
              ),
              const SizedBox(width: 8),
              const Expanded(
                child: Text('考核结果',
                    style: TextStyle(fontWeight: FontWeight.w700)),
              ),
              CreatorTag(
                label: passed ? '考核通过' : '未通过',
                color: passed ? AppColors.sage : AppColors.statusFailed,
              ),
            ],
          ),
          const SizedBox(height: 12),
          Text(
            '${item.score} 分',
            style: Theme.of(context).textTheme.headlineSmall?.copyWith(
                  color: passed ? AppColors.sage : AppColors.statusFailed,
                  fontWeight: FontWeight.w800,
                ),
          ),
          if (item.assessmentComment != null &&
              item.assessmentComment!.isNotEmpty) ...[
            const SizedBox(height: 8),
            Text('评语：${item.assessmentComment}'),
          ],
          if (item.assessedAt != null) ...[
            const SizedBox(height: 6),
            Text(
              '录入时间：${DateFormat('yyyy-MM-dd HH:mm').format(item.assessedAt!.toLocal())}',
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ],
        ],
      ),
    );
  }
}
