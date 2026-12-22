import 'dart:async';

import 'package:chewie/chewie.dart';
import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';
import 'package:video_player/video_player.dart';

import '../../core/config/app_config.dart';
import '../../core/network/api_exception.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../data/creator_course_repository.dart';
import '../models/creator_course.dart';
import '../widgets/creator_widgets.dart';

class CourseLearningPage extends StatefulWidget {
  const CourseLearningPage({
    super.key,
    required this.courseId,
    required this.lessonId,
  });

  final int courseId;
  final int lessonId;

  @override
  State<CourseLearningPage> createState() => _CourseLearningPageState();
}

class _CourseLearningPageState extends State<CourseLearningPage> {
  VideoPlayerController? _videoController;
  ChewieController? _chewieController;
  Timer? _saveTimer;
  CreatorCourseLesson? _lesson;
  CreatorCourseDetail? _course;
  bool _loading = true;
  bool _saving = false;
  bool _completedSaved = false;
  int _courseProgress = 0;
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
      CreatorCourseLesson? lesson;
      for (final item in detail.lessons) {
        if (item.id == widget.lessonId) {
          lesson = item;
          break;
        }
      }
      if (!mounted) return;
      if (lesson == null) {
        setState(() {
          _error = '课时不存在';
          _loading = false;
        });
        return;
      }
      if (lesson.locked) {
        setState(() {
          _error = '报名后即可解锁完整课程视频';
          _loading = false;
        });
        return;
      }
      if (lesson.videoUrl == null || lesson.videoUrl!.isEmpty) {
        setState(() {
          _error = '该课时视频尚未上传';
          _loading = false;
        });
        return;
      }
      setState(() {
        _course = detail;
        _lesson = lesson;
        _courseProgress = detail.enrollment?.progressPercent ?? 0;
      });
      await _initializePlayer(lesson);
    } on ApiException catch (error) {
      if (mounted) {
        setState(() {
          _error = error.message;
          _loading = false;
        });
      }
    } catch (error) {
      if (mounted) {
        setState(() {
          _error = '课程视频加载失败';
          _loading = false;
        });
      }
      debugPrint('CourseLearningPage load failed: $error');
    }
  }

  Future<void> _initializePlayer(CreatorCourseLesson lesson) async {
    final resolved = AppConfig.resolveAssetUrl(lesson.videoUrl);
    try {
      final controller = VideoPlayerController.networkUrl(Uri.parse(resolved));
      _videoController = controller;
      await controller.initialize();
      if (!mounted || _videoController != controller) {
        await controller.dispose();
        return;
      }
      if (lesson.progressSeconds > 0 &&
          lesson.progressSeconds < controller.value.duration.inSeconds) {
        await controller.seekTo(Duration(seconds: lesson.progressSeconds));
      }
      controller.addListener(_handleVideoTick);
      _chewieController = ChewieController(
        videoPlayerController: controller,
        autoPlay: false,
        looping: false,
        allowFullScreen: true,
        allowMuting: true,
        aspectRatio: controller.value.aspectRatio == 0
            ? 16 / 9
            : controller.value.aspectRatio,
        materialProgressColors: ChewieProgressColors(
          playedColor: AppColors.sage,
          handleColor: AppColors.secondary,
          bufferedColor: AppColors.sage.withValues(alpha: 0.3),
          backgroundColor: Colors.white24,
        ),
        errorBuilder: (context, message) => Center(
          child: Padding(
            padding: const EdgeInsets.all(AppSpacing.lg),
            child: Text(
              '视频播放失败\n$message',
              textAlign: TextAlign.center,
              style: const TextStyle(color: Colors.white70),
            ),
          ),
        ),
      );
      _completedSaved = lesson.completed;
      _saveTimer = Timer.periodic(const Duration(seconds: 10), (_) {
        _saveProgress(silent: true);
      });
      if (mounted) setState(() => _loading = false);
    } catch (error) {
      if (mounted) {
        setState(() {
          _error = '视频加载失败：$error';
          _loading = false;
        });
      }
    }
  }

  void _handleVideoTick() {
    final controller = _videoController;
    if (controller == null || !controller.value.isInitialized) return;
    final value = controller.value;
    if (!_completedSaved &&
        value.duration > Duration.zero &&
        value.position >= value.duration - const Duration(milliseconds: 500)) {
      _completedSaved = true;
      _saveProgress(completed: true, silent: true);
    }
  }

  Future<void> _saveProgress({
    bool completed = false,
    bool silent = false,
  }) async {
    final lesson = _lesson;
    final controller = _videoController;
    if (lesson == null || controller == null || _saving) return;
    if (!controller.value.isInitialized) return;
    final seconds = controller.value.position.inSeconds
        .clamp(0, controller.value.duration.inSeconds > 0
            ? controller.value.duration.inSeconds
            : 1 << 30)
        .toInt();
    if (!silent && mounted) setState(() => _saving = true);
    try {
      final result = await _repository.updateProgress(
        lesson.id,
        progressSeconds: seconds,
        completed: completed || _completedSaved,
      );
      if (!mounted) return;
      setState(() {
        _courseProgress = result.courseProgressPercent;
        _lesson = CreatorCourseLesson(
          id: lesson.id,
          chapterTitle: lesson.chapterTitle,
          title: lesson.title,
          summary: lesson.summary,
          teacherName: lesson.teacherName,
          durationSeconds: lesson.durationSeconds,
          videoSource: lesson.videoSource,
          videoSourceLabel: lesson.videoSourceLabel,
          videoUrl: lesson.videoUrl,
          coverUrl: lesson.coverUrl,
          previewAllowed: lesson.previewAllowed,
          locked: lesson.locked,
          progressSeconds: result.progressSeconds,
          completed: result.completed,
          sortOrder: lesson.sortOrder,
        );
      });
      if (!silent) {
        ScaffoldMessenger.of(context)
          ..hideCurrentSnackBar()
          ..showSnackBar(const SnackBar(content: Text('学习进度已保存')));
      }
    } on ApiException catch (error) {
      if (!silent && mounted) {
        ScaffoldMessenger.of(context)
          ..hideCurrentSnackBar()
          ..showSnackBar(SnackBar(content: Text(error.message)));
      }
    } catch (error) {
      debugPrint('save course progress failed: $error');
    } finally {
      if (mounted && !silent) setState(() => _saving = false);
    }
  }

  @override
  void dispose() {
    _saveTimer?.cancel();
    final controller = _videoController;
    final lesson = _lesson;
    if (controller != null &&
        controller.value.isInitialized &&
        lesson != null) {
      final seconds = controller.value.position.inSeconds;
      unawaited(_repository.updateProgress(
        lesson.id,
        progressSeconds: seconds,
        completed: _completedSaved,
      ).catchError((_) => CreatorCourseProgress(
            lessonId: lesson.id,
            progressSeconds: seconds,
            completed: _completedSaved,
            courseProgressPercent: _courseProgress,
          )));
      controller.removeListener(_handleVideoTick);
    }
    _chewieController?.dispose();
    _videoController?.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return CreatorScreen(
      title: '课程学习',
      onBack: () => context.pop(),
      padding: EdgeInsets.zero,
      child: _buildBody(context),
    );
  }

  Widget _buildBody(BuildContext context) {
    if (_loading) {
      return const Center(child: CircularProgressIndicator());
    }
    if (_error != null) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              const Icon(Icons.ondemand_video_rounded,
                  color: AppColors.taupe, size: 52),
              const SizedBox(height: 12),
              Text(_error!, textAlign: TextAlign.center),
              const SizedBox(height: 14),
              OutlinedButton(onPressed: _load, child: const Text('重新加载')),
            ],
          ),
        ),
      );
    }
    final lesson = _lesson!;
    final course = _course!;
    return ListView(
      padding: const EdgeInsets.fromLTRB(20, 12, 20, 30),
      children: [
        Text(
          course.title,
          style: Theme.of(context).textTheme.bodySmall,
        ),
        const SizedBox(height: 4),
        Text(
          lesson.title,
          style: Theme.of(context).textTheme.headlineSmall,
        ),
        if (lesson.chapterTitle != null &&
            lesson.chapterTitle!.isNotEmpty) ...[
          const SizedBox(height: 4),
          Text(
            lesson.chapterTitle!,
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ],
        const SizedBox(height: 14),
        ClipRRect(
          borderRadius: BorderRadius.circular(AppSpacing.radiusHero),
          child: Container(
            color: Colors.black,
            child: AspectRatio(
              aspectRatio: _videoController!.value.aspectRatio == 0
                  ? 16 / 9
                  : _videoController!.value.aspectRatio,
              child: Chewie(controller: _chewieController!),
            ),
          ),
        ),
        const SizedBox(height: 14),
        GlassPanel(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  const Expanded(
                    child: Text('学习进度',
                        style: TextStyle(fontWeight: FontWeight.w700)),
                  ),
                  Text('$_courseProgress%',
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
                  value: _courseProgress.clamp(0, 100) / 100,
                  minHeight: 7,
                  backgroundColor: AppColors.sageTint,
                ),
              ),
              const SizedBox(height: 8),
              Text(
                '播放进度每 10 秒自动保存，退出页面时也会保存。',
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ],
          ),
        ),
        if (lesson.summary.isNotEmpty) ...[
          const SizedBox(height: 18),
          const CreatorSectionHeader(title: '课时简介'),
          const SizedBox(height: 8),
          Text(lesson.summary, style: const TextStyle(height: 1.6)),
        ],
        const SizedBox(height: 16),
        OutlinedButton.icon(
          onPressed: _saving ? null : () => _saveProgress(),
          icon: const Icon(Icons.save_outlined),
          label: Text(_saving ? '保存中…' : '保存当前进度'),
        ),
      ],
    );
  }
}
