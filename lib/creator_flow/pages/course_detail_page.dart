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

class CourseDetailPage extends StatefulWidget {
  const CourseDetailPage({super.key, required this.courseId});

  final int courseId;

  @override
  State<CourseDetailPage> createState() => _CourseDetailPageState();
}

class _CourseDetailPageState extends State<CourseDetailPage> {
  CreatorCourseDetail? _detail;
  int? _selectedSessionId;
  bool _loading = true;
  bool _enrolling = false;
  String? _error;

  CreatorCourseRepository get _repository =>
      context.read<CreatorCourseRepository>();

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
      final detail = await _repository.fetchCourse(widget.courseId);
      if (!mounted) return;
      final sessions = detail.sessions;
      int? selected = _selectedSessionId;
      if (selected != null && !sessions.any((item) => item.id == selected)) {
        selected = null;
      }
      selected ??= detail.enrollment?.sessionId;
      if (selected == null && sessions.isNotEmpty) {
        final open = sessions.where((item) => item.open).toList();
        selected = open.isNotEmpty ? open.first.id : sessions.first.id;
      }
      setState(() {
        _detail = detail;
        _selectedSessionId = selected;
      });
    } on ApiException catch (error) {
      if (mounted) setState(() => _error = error.message);
    } catch (error) {
      if (mounted) setState(() => _error = '课程详情加载失败');
      debugPrint('CourseDetailPage load failed: $error');
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _enroll() async {
    final detail = _detail;
    if (detail == null || _enrolling) return;
    if (detail.isOffline && _selectedSessionId == null) {
      _toast('请先选择培训场次');
      return;
    }
    setState(() => _enrolling = true);
    try {
      final enrollment = await _repository.enroll(
        widget.courseId,
        sessionId: detail.isOffline ? _selectedSessionId : null,
      );
      if (!mounted) return;
      _toast('报名成功');
      await _load();
      if (!mounted) return;
      await context.push('/course-enrollment/${enrollment.id}');
      if (mounted) _load();
    } on ApiException catch (error) {
      if (mounted) _toast(error.message);
    } catch (error) {
      if (mounted) _toast('报名失败，请稍后重试');
      debugPrint('CourseDetailPage enroll failed: $error');
    } finally {
      if (mounted) setState(() => _enrolling = false);
    }
  }

  Future<void> _openLesson(CreatorCourseLesson lesson) async {
    if (lesson.locked) {
      _toast('报名后即可解锁完整课程视频');
      return;
    }
    if (lesson.videoUrl == null || lesson.videoUrl!.isEmpty) {
      _toast('该课时视频尚未上传');
      return;
    }
    await context.push('/course-lesson/${widget.courseId}/${lesson.id}');
    if (mounted) _load();
  }

  Future<void> _openEnrollment(int enrollmentId) async {
    await context.push('/course-enrollment/$enrollmentId');
    if (mounted) _load();
  }

  void _toast(String message) {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
  }

  @override
  Widget build(BuildContext context) {
    return CreatorScreen(
      title: '课程详情',
      onBack: () => context.pop(),
      padding: EdgeInsets.zero,
      child: _buildBody(context),
    );
  }

  Widget _buildBody(BuildContext context) {
    if (_loading && _detail == null) {
      return const Center(child: CircularProgressIndicator());
    }
    if (_error != null && _detail == null) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              const Icon(Icons.cloud_off_rounded,
                  color: AppColors.statusFailed, size: 42),
              const SizedBox(height: 12),
              Text(_error!, textAlign: TextAlign.center),
              const SizedBox(height: 14),
              OutlinedButton(onPressed: _load, child: const Text('重新加载')),
            ],
          ),
        ),
      );
    }
    final detail = _detail!;
    return RefreshIndicator(
      onRefresh: _load,
      child: ListView(
        padding: const EdgeInsets.fromLTRB(20, 12, 20, 30),
        children: [
          _CourseHero(detail: detail),
          const SizedBox(height: 18),
          if (detail.description.isNotEmpty) ...[
            const CreatorSectionHeader(title: '课程介绍'),
            const SizedBox(height: 8),
            Text(detail.description, style: const TextStyle(height: 1.65)),
            const SizedBox(height: 18),
          ],
          if (detail.highlights.isNotEmpty) ...[
            const CreatorSectionHeader(title: '课程亮点'),
            const SizedBox(height: 10),
            ...detail.highlights.map(
              (item) => Padding(
                padding: const EdgeInsets.only(bottom: 9),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Icon(Icons.check_circle_rounded,
                        color: AppColors.sage, size: 18),
                    const SizedBox(width: 8),
                    Expanded(child: Text(item)),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 12),
          ],
          if (detail.isOffline) ...[
            const CreatorSectionHeader(
              title: '培训场次',
              subtitle: '选择城市和期数后报名，凭证码用于现场签到',
            ),
            const SizedBox(height: 10),
            if (detail.sessions.isEmpty)
              const GlassPanel(child: Text('暂无可报名场次，请稍后关注后台发布。'))
            else
              ...detail.sessions.map(
                (session) => Padding(
                  padding: const EdgeInsets.only(bottom: 10),
                  child: _SessionTile(
                    session: session,
                    selected: session.id == _selectedSessionId,
                    onTap: () {
                      if (!session.enrolled && !session.open) {
                        _toast(session.status == 'OPEN' ? '该场次名额已满' : '该场次当前不可报名');
                        return;
                      }
                      setState(() => _selectedSessionId = session.id);
                    },
                  ),
                ),
              ),
            const SizedBox(height: 8),
          ],
          CreatorSectionHeader(
            title: '课程课时',
            subtitle: detail.enrolled
                ? '已解锁全部课时，可继续学习并保存进度'
                : '报名后解锁完整视频，未报名仅可查看目录',
          ),
          const SizedBox(height: 10),
          if (detail.lessons.isEmpty)
            const GlassPanel(child: Text('课程视频正在准备中。'))
          else
            ...detail.lessons.map(
              (lesson) => Padding(
                padding: const EdgeInsets.only(bottom: 10),
                child: _LessonTile(
                  lesson: lesson,
                  onTap: () => _openLesson(lesson),
                ),
              ),
            ),
          const SizedBox(height: 10),
          if (detail.enrollment != null)
            _EnrollmentSummary(enrollment: detail.enrollment!)
          else
            const GlassPanel(
              child: Text('报名成功后会生成专属凭证码；线下课程由管理员核验签到，考核结果由管理员录入。'),
            ),
          const SizedBox(height: 18),
          _buildBottomActions(detail),
        ],
      ),
    );
  }

  Widget _buildBottomActions(CreatorCourseDetail detail) {
    final enrollment = detail.enrollment;
    if (enrollment != null) {
      final nextLessonId = enrollment.nextLessonId;
      CreatorCourseLesson? nextLesson;
      if (nextLessonId != null) {
        for (final lesson in detail.lessons) {
          if (lesson.id == nextLessonId) {
            nextLesson = lesson;
            break;
          }
        }
      }
      return Row(
        children: [
          Expanded(
            child: OutlinedButton(
              onPressed: () => _openEnrollment(enrollment.id),
              child: const Text('查看报名凭证'),
            ),
          ),
          if (nextLesson != null) ...[
            const SizedBox(width: 10),
            Expanded(
              child: FilledButton(
                onPressed: () => _openLesson(nextLesson!),
                child: Text(nextLesson.progressSeconds > 0 ? '继续学习' : '开始学习'),
              ),
            ),
          ],
        ],
      );
    }
    final offline = detail.isOffline;
    final selected = offline && _selectedSessionId != null
        ? detail.sessions.where((item) => item.id == _selectedSessionId).firstOrNull
        : null;
    final canEnroll = !offline || (selected != null && selected.open);
    return FilledButton(
      onPressed: (_enrolling || !canEnroll) ? null : _enroll,
      child: Text(
        _enrolling
            ? '报名中…'
            : offline
                ? (canEnroll ? '立即报名' : '请选择可报名场次')
                : '立即报名并解锁视频',
      ),
    );
  }
}

class _CourseHero extends StatelessWidget {
  const _CourseHero({required this.detail});

  final CreatorCourseDetail detail;

  @override
  Widget build(BuildContext context) {
    final enrollment = detail.enrollment;
    return Container(
      padding: const EdgeInsets.all(20),
      decoration: BoxDecoration(
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [Color(0xFF7C9A7E), Color(0xFF9DB48F), Color(0xFFC9A96E)],
        ),
        borderRadius: BorderRadius.circular(AppSpacing.radiusHero),
        boxShadow: AppColors.shadowButton,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              CreatorTag(
                label: detail.typeLabel,
                color: Colors.white,
                icon: Icons.auto_awesome_rounded,
              ),
              if (enrollment != null) ...[
                const SizedBox(width: 8),
                CreatorTag(
                  label: '已报名',
                  color: Colors.white,
                  icon: Icons.check_circle_rounded,
                ),
              ],
            ],
          ),
          const SizedBox(height: 12),
          Text(
            detail.title,
            style: Theme.of(context).textTheme.headlineSmall?.copyWith(
                  color: Colors.white,
                  fontWeight: FontWeight.w700,
                ),
          ),
          if (detail.subtitle.isNotEmpty) ...[
            const SizedBox(height: 8),
            Text(
              detail.subtitle,
              style: TextStyle(
                color: Colors.white.withValues(alpha: 0.88),
                height: 1.5,
              ),
            ),
          ],
          const SizedBox(height: 14),
          Wrap(
            spacing: 12,
            runSpacing: 6,
            children: [
              _HeroMeta(
                icon: Icons.person_outline_rounded,
                text: detail.teacherName == null || detail.teacherName!.isEmpty
                    ? '平台讲师'
                    : detail.teacherName!,
              ),
              _HeroMeta(
                icon: Icons.video_library_outlined,
                text: '${detail.lessonCount} 个课时',
              ),
              _HeroMeta(
                icon: Icons.verified_outlined,
                text: '${detail.passScore} 分通过',
              ),
            ],
          ),
          if (enrollment != null) ...[
            const SizedBox(height: 14),
            ClipRRect(
              borderRadius: BorderRadius.circular(AppSpacing.radiusPill),
              child: LinearProgressIndicator(
                value: enrollment.progress,
                minHeight: 7,
                backgroundColor: Colors.white.withValues(alpha: 0.28),
                valueColor: const AlwaysStoppedAnimation(Colors.white),
              ),
            ),
            const SizedBox(height: 6),
            Text(
              '学习进度 ${enrollment.progressPercent}%',
              style: TextStyle(
                color: Colors.white.withValues(alpha: 0.9),
                fontSize: 11.5,
              ),
            ),
          ],
        ],
      ),
    );
  }
}

class _HeroMeta extends StatelessWidget {
  const _HeroMeta({required this.icon, required this.text});

  final IconData icon;
  final String text;

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Icon(icon, size: 15, color: Colors.white.withValues(alpha: 0.88)),
        const SizedBox(width: 4),
        Text(
          text,
          style: TextStyle(
            color: Colors.white.withValues(alpha: 0.9),
            fontSize: 11.5,
          ),
        ),
      ],
    );
  }
}

class _SessionTile extends StatelessWidget {
  const _SessionTile({
    required this.session,
    required this.selected,
    required this.onTap,
  });

  final CreatorCourseSession session;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final date = _range(session.startAt, session.endAt);
    final disabled = !session.open && !session.enrolled;
    return Opacity(
      opacity: disabled ? 0.62 : 1,
      child: GlassPanel(
        onTap: onTap,
        padding: const EdgeInsets.all(14),
        borderColor: selected
            ? AppColors.sage
            : AppColors.taupe.withValues(alpha: 0.16),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Icon(
              selected
                  ? Icons.radio_button_checked_rounded
                  : Icons.radio_button_off_rounded,
              color: selected ? AppColors.sage : AppColors.taupe,
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: Text(
                          '${session.city} · ${session.term}',
                          style: const TextStyle(fontWeight: FontWeight.w700),
                        ),
                      ),
                      if (session.enrolled)
                        const CreatorTag(
                          label: '已报名',
                          color: AppColors.sage,
                          icon: Icons.check_circle_rounded,
                        )
                      else
                        CreatorTag(
                          label: session.statusLabel,
                          color: session.open ? AppColors.sage : AppColors.statusFailed,
                        ),
                    ],
                  ),
                  const SizedBox(height: 6),
                  Text(date, style: Theme.of(context).textTheme.bodySmall),
                  const SizedBox(height: 4),
                  Text(session.address,
                      style: Theme.of(context).textTheme.bodySmall),
                  const SizedBox(height: 6),
                  Text(
                    '剩余 ${session.remainingSeats} / ${session.capacity} 席'
                    '${session.teacherName == null ? '' : ' · ${session.teacherName}'}',
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  String _range(DateTime? start, DateTime? end) {
    if (start == null) return '时间待定';
    final f = DateFormat('M月d日 HH:mm');
    if (end == null) return f.format(start.toLocal());
    return '${f.format(start.toLocal())} - ${f.format(end.toLocal())}';
  }
}

class _LessonTile extends StatelessWidget {
  const _LessonTile({required this.lesson, required this.onTap});

  final CreatorCourseLesson lesson;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return GlassPanel(
      onTap: onTap,
      padding: const EdgeInsets.all(14),
      child: Row(
        children: [
          Container(
            width: 42,
            height: 42,
            decoration: BoxDecoration(
              color: lesson.locked
                  ? AppColors.taupe.withValues(alpha: 0.12)
                  : AppColors.sage.withValues(alpha: 0.12),
              borderRadius: BorderRadius.circular(14),
            ),
            child: Icon(
              lesson.locked
                  ? Icons.lock_outline_rounded
                  : (lesson.completed
                      ? Icons.check_circle_rounded
                      : Icons.play_arrow_rounded),
              color: lesson.locked ? AppColors.taupe : AppColors.sage,
            ),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                if (lesson.chapterTitle != null &&
                    lesson.chapterTitle!.isNotEmpty)
                  Text(
                    lesson.chapterTitle!,
                    style: theme.textTheme.bodySmall,
                  ),
                const SizedBox(height: 2),
                Text(
                  lesson.title,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: theme.textTheme.titleSmall,
                ),
                const SizedBox(height: 4),
                Text(
                  _durationLabel(lesson.durationSeconds),
                  style: theme.textTheme.bodySmall,
                ),
                if (!lesson.locked && lesson.progressSeconds > 0) ...[
                  const SizedBox(height: 7),
                  ClipRRect(
                    borderRadius: BorderRadius.circular(AppSpacing.radiusPill),
                    child: LinearProgressIndicator(
                      value: lesson.progress,
                      minHeight: 4,
                      backgroundColor: AppColors.sageTint,
                    ),
                  ),
                ],
              ],
            ),
          ),
          const SizedBox(width: 8),
          Icon(
            lesson.locked
                ? Icons.lock_rounded
                : Icons.chevron_right_rounded,
            color: AppColors.taupe,
          ),
        ],
      ),
    );
  }

  String _durationLabel(int seconds) {
    if (seconds <= 0) return '视频待上传';
    final minutes = seconds ~/ 60;
    final remain = seconds % 60;
    return '${minutes.toString().padLeft(2, '0')}:${remain.toString().padLeft(2, '0')}';
  }
}

class _EnrollmentSummary extends StatelessWidget {
  const _EnrollmentSummary({required this.enrollment});

  final CreatorCourseEnrollment enrollment;

  @override
  Widget build(BuildContext context) {
    return GlassPanel(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text('报名状态', style: TextStyle(fontWeight: FontWeight.w700)),
          const SizedBox(height: 8),
          Text('凭证码：${enrollment.enrollmentNo}'),
          if (enrollment.isOffline)
            Text(enrollment.checkedIn
                ? '签到状态：已签到'
                : '签到状态：未签到，请向管理员出示凭证码'),
          if (enrollment.hasAssessment)
            Text(
              '考核结果：${enrollment.score} 分 · ${enrollment.passed == true ? '通过' : '未通过'}',
            )
          else
            const Text('考核结果：待管理员录入'),
        ],
      ),
    );
  }
}

extension _FirstOrNull<T> on Iterable<T> {
  T? get firstOrNull {
    final iterator = this.iterator;
    if (iterator.moveNext()) return iterator.current;
    return null;
  }
}
