import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';

import '../../core/network/api_exception.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../data/creator_course_repository.dart';
import '../models/creator_course.dart';
import '../widgets/creator_widgets.dart';

/// 课程中心：真实课程接口驱动，保留四 Tab 与现有视觉体系。
class CourseCenterPage extends StatefulWidget {
  const CourseCenterPage({super.key});

  @override
  State<CourseCenterPage> createState() => _CourseCenterPageState();
}

class _CourseCenterPageState extends State<CourseCenterPage> {
  final _searchController = TextEditingController();
  List<CreatorCourseSummary> _courses = const [];
  String _filter = 'ALL';
  bool _loading = true;
  String? _error;

  CreatorCourseRepository get _repository =>
      context.read<CreatorCourseRepository>();

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _searchController.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    if (!mounted) return;
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final type = switch (_filter) {
        'ONLINE' => 'ONLINE',
        'OFFLINE' => 'OFFLINE',
        _ => null,
      };
      final courses = await _repository.fetchCourses(
        type: type,
        keyword: _searchController.text.trim().isEmpty
            ? null
            : _searchController.text.trim(),
        enrolledOnly: _filter == 'ENROLLED',
      );
      if (!mounted) return;
      setState(() => _courses = courses);
    } on ApiException catch (error) {
      if (!mounted) return;
      setState(() => _error = error.message);
    } catch (error) {
      if (!mounted) return;
      setState(() => _error = '课程加载失败，请稍后重试');
      debugPrint('CourseCenterPage load failed: $error');
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _openDetail(int courseId) async {
    await context.push('/course-detail/$courseId');
    if (mounted) _load();
  }

  Future<void> _openEnrollments() async {
    await context.push('/course-enrollments');
    if (mounted) _load();
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final offlineCourses = _courses.where((item) => item.isOffline).toList();
    final bannerCourse = offlineCourses.isNotEmpty
        ? offlineCourses.first
        : (_courses.isNotEmpty ? _courses.first : null);
    return CreatorScreen(
      padding: EdgeInsets.zero,
      child: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 26),
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.center,
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('课程中心', style: theme.textTheme.headlineSmall),
                      const SizedBox(height: 4),
                      Text(
                        '真实课程视频、报名、签到与考核',
                        style: theme.textTheme.bodySmall,
                      ),
                    ],
                  ),
                ),
                TextButton.icon(
                  onPressed: _openEnrollments,
                  icon: const Icon(Icons.confirmation_number_outlined, size: 18),
                  label: const Text('我的报名'),
                ),
              ],
            ),
            const SizedBox(height: 12),
            TextField(
              controller: _searchController,
              textInputAction: TextInputAction.search,
              onSubmitted: (_) => _load(),
              decoration: InputDecoration(
                hintText: '搜索课程、讲师或关键词',
                prefixIcon: const Icon(Icons.search_rounded),
                suffixIcon: IconButton(
                  tooltip: '搜索',
                  onPressed: _load,
                  icon: const Icon(Icons.arrow_forward_rounded),
                ),
                filled: true,
                fillColor: Colors.white.withValues(alpha: 0.72),
                border: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(AppSpacing.radiusMd),
                  borderSide: BorderSide.none,
                ),
              ),
            ),
            const SizedBox(height: 14),
            if (bannerCourse != null) ...[
              _CourseBanner(
                course: bannerCourse,
                onTap: () => _openDetail(bannerCourse.id),
              ),
              const SizedBox(height: 18),
            ],
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                _FilterPill(
                  label: '全部',
                  selected: _filter == 'ALL',
                  onTap: () => _changeFilter('ALL'),
                ),
                _FilterPill(
                  label: '线上课程',
                  selected: _filter == 'ONLINE',
                  onTap: () => _changeFilter('ONLINE'),
                ),
                _FilterPill(
                  label: '线下培训',
                  selected: _filter == 'OFFLINE',
                  onTap: () => _changeFilter('OFFLINE'),
                ),
                _FilterPill(
                  label: '已报名',
                  selected: _filter == 'ENROLLED',
                  onTap: () => _changeFilter('ENROLLED'),
                ),
              ],
            ),
            const SizedBox(height: 16),
            if (_loading)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 48),
                child: Center(child: CircularProgressIndicator()),
              )
            else if (_error != null)
              _ErrorCard(message: _error!, onRetry: _load)
            else if (_courses.isEmpty)
              _EmptyCard(
                message: _filter == 'ENROLLED'
                    ? '你还没有报名课程，先去选一门课程吧'
                    : '暂时没有符合条件的课程',
                onRetry: _load,
              )
            else
              ..._courses.map(
                (course) => Padding(
                  padding: const EdgeInsets.only(bottom: 12),
                  child: _CourseCard(
                    course: course,
                    onTap: () => _openDetail(course.id),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }

  void _changeFilter(String value) {
    if (_filter == value) return;
    setState(() => _filter = value);
    _load();
  }
}

class _FilterPill extends StatelessWidget {
  const _FilterPill({
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTap: onTap,
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 160),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
        decoration: BoxDecoration(
          color: selected
              ? AppColors.sage
              : Colors.white.withValues(alpha: 0.68),
          borderRadius: BorderRadius.circular(AppSpacing.radiusPill),
          border: Border.all(
            color: selected
                ? AppColors.sage
                : AppColors.taupe.withValues(alpha: 0.18),
          ),
        ),
        child: Text(
          label,
          style: TextStyle(
            color: selected ? Colors.white : AppColors.charcoal,
            fontSize: 12.5,
            fontWeight: FontWeight.w600,
          ),
        ),
      ),
    );
  }
}

class _CourseBanner extends StatelessWidget {
  const _CourseBanner({required this.course, required this.onTap});

  final CreatorCourseSummary course;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return GestureDetector(
      onTap: onTap,
      child: Container(
        constraints: const BoxConstraints(minHeight: 184),
        clipBehavior: Clip.antiAlias,
        decoration: BoxDecoration(
          gradient: const LinearGradient(
            begin: Alignment.topLeft,
            end: Alignment.bottomRight,
            colors: [
              Color(0xFF7C9A7E),
              Color(0xFF9DB48F),
              Color(0xFFC9A96E),
            ],
          ),
          borderRadius: BorderRadius.circular(AppSpacing.radiusHero),
          boxShadow: AppColors.shadowButton,
        ),
        child: Stack(
          children: [
            Positioned(
              right: -28,
              top: -42,
              child: Container(
                width: 180,
                height: 180,
                decoration: BoxDecoration(
                  color: Colors.white.withValues(alpha: 0.14),
                  shape: BoxShape.circle,
                ),
              ),
            ),
            Positioned(
              right: 24,
              bottom: 8,
              child: Icon(
                Icons.school_rounded,
                size: 92,
                color: Colors.white.withValues(alpha: 0.16),
              ),
            ),
            Padding(
              padding: const EdgeInsets.all(20),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      CreatorTag(
                        label: course.typeLabel,
                        color: Colors.white,
                        icon: Icons.auto_awesome_rounded,
                      ),
                      const SizedBox(width: 8),
                      if (course.enrolled)
                        const CreatorTag(
                          label: '已报名',
                          color: Colors.white,
                          icon: Icons.check_circle_rounded,
                        ),
                    ],
                  ),
                  const SizedBox(height: 10),
                  Text(
                    course.title,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: theme.textTheme.titleLarge?.copyWith(
                      color: Colors.white,
                      fontSize: 18,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  const SizedBox(height: 6),
                  Text(
                    course.subtitle.isEmpty ? course.meta : course.subtitle,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      color: Colors.white.withValues(alpha: 0.86),
                      fontSize: 12,
                      height: 1.4,
                    ),
                  ),
                  const SizedBox(height: 14),
                  Align(
                    alignment: Alignment.centerRight,
                    child: FilledButton(
                      style: FilledButton.styleFrom(
                        backgroundColor: Colors.white,
                        foregroundColor: AppColors.sage,
                        minimumSize: const Size(104, 38),
                        padding: const EdgeInsets.symmetric(horizontal: 16),
                      ),
                      onPressed: onTap,
                      child: Text(
                        course.enrolled ? '继续学习' : '查看课程',
                        style: const TextStyle(fontSize: 13),
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _CourseCard extends StatelessWidget {
  const _CourseCard({required this.course, required this.onTap});

  final CreatorCourseSummary course;
  final VoidCallback onTap;

  static const _covers = [
    [Color(0xFF7C9A7E), Color(0xFFA9C3A6)],
    [Color(0xFFC9A96E), Color(0xFFE7D3A1)],
    [Color(0xFF6E8B9A), Color(0xFFA7C4D0)],
  ];

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final cover = _covers[course.id.abs() % _covers.length];
    return GlassPanel(
      padding: EdgeInsets.zero,
      onTap: onTap,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            height: 106,
            decoration: BoxDecoration(
              gradient: LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: cover,
              ),
            ),
            child: Stack(
              children: [
                Positioned(
                  left: 14,
                  top: 12,
                  child: Container(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 10,
                      vertical: 5,
                    ),
                    decoration: BoxDecoration(
                      color: Colors.black.withValues(alpha: 0.18),
                      borderRadius: BorderRadius.circular(AppSpacing.radiusPill),
                    ),
                    child: Text(
                      course.typeLabel,
                      style: const TextStyle(
                        color: Colors.white,
                        fontSize: 11,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
                ),
                if (course.enrolled)
                  Positioned(
                    right: 12,
                    top: 12,
                    child: Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 9,
                        vertical: 5,
                      ),
                      decoration: BoxDecoration(
                        color: Colors.white.withValues(alpha: 0.88),
                        borderRadius: BorderRadius.circular(AppSpacing.radiusPill),
                      ),
                      child: Text(
                        '${course.progressPercent}%',
                        style: const TextStyle(
                          color: AppColors.sage,
                          fontSize: 10.5,
                          fontWeight: FontWeight.w700,
                        ),
                      ),
                    ),
                  ),
                Center(
                  child: Icon(
                    course.isOffline
                        ? Icons.school_rounded
                        : Icons.play_circle_fill_rounded,
                    color: Colors.white.withValues(alpha: 0.82),
                    size: 44,
                  ),
                ),
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.all(14),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  course.title,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: theme.textTheme.titleMedium,
                ),
                const SizedBox(height: 5),
                Text(
                  course.subtitle,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: theme.textTheme.bodySmall,
                ),
                const SizedBox(height: 8),
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        course.meta,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: theme.textTheme.bodySmall,
                      ),
                    ),
                    const SizedBox(width: 8),
                    Text(
                      '${course.lessonCount} 节',
                      style: theme.textTheme.bodySmall,
                    ),
                  ],
                ),
                if (course.enrolled) ...[
                  const SizedBox(height: 10),
                  ClipRRect(
                    borderRadius: BorderRadius.circular(AppSpacing.radiusPill),
                    child: LinearProgressIndicator(
                      value: course.progress,
                      minHeight: 6,
                      backgroundColor: AppColors.sageTint,
                    ),
                  ),
                ],
                const SizedBox(height: 10),
                Row(
                  mainAxisAlignment: MainAxisAlignment.end,
                  children: [
                    TextButton(
                      onPressed: onTap,
                      child: Text(
                        course.enrolled
                            ? (course.progressPercent > 0 ? '继续学习' : '查看课程')
                            : (course.isOffline ? '查看场次' : '查看课程'),
                      ),
                    ),
                  ],
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _ErrorCard extends StatelessWidget {
  const _ErrorCard({required this.message, required this.onRetry});

  final String message;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    return GlassPanel(
      child: Column(
        children: [
          const Icon(Icons.cloud_off_rounded, color: AppColors.statusFailed),
          const SizedBox(height: 10),
          Text(message, textAlign: TextAlign.center),
          const SizedBox(height: 12),
          OutlinedButton(onPressed: onRetry, child: const Text('重新加载')),
        ],
      ),
    );
  }
}

class _EmptyCard extends StatelessWidget {
  const _EmptyCard({required this.message, required this.onRetry});

  final String message;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    return GlassPanel(
      child: Column(
        children: [
          const Icon(Icons.menu_book_rounded, color: AppColors.sage, size: 36),
          const SizedBox(height: 10),
          Text(message, textAlign: TextAlign.center),
          const SizedBox(height: 12),
          OutlinedButton(onPressed: onRetry, child: const Text('刷新课程')),
        ],
      ),
    );
  }
}
