import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:provider/provider.dart';

import 'package:opc_ai_creator/core/network/api_client.dart';
import 'package:opc_ai_creator/core/theme/app_theme.dart';
import 'package:opc_ai_creator/creator_flow/data/creator_course_repository.dart';
import 'package:opc_ai_creator/creator_flow/models/creator_course.dart';
import 'package:opc_ai_creator/creator_flow/pages/course_center_page.dart';

class _FakeCourseRepository extends CreatorCourseRepository {
  _FakeCourseRepository() : super(ApiClient(onUnauthorized: () {}));

  @override
  Future<List<CreatorCourseSummary>> fetchCourses({
    String? type,
    String? keyword,
    bool enrolledOnly = false,
  }) async {
    return const [
      CreatorCourseSummary(
        id: 1,
        courseNo: 'CRS-DEMO-OFFLINE',
        title: 'AI 电商创作训练营',
        subtitle: '真实课程视频与线下培训',
        type: 'OFFLINE',
        typeLabel: '线下培训',
        coverUrl: null,
        teacherName: '陈老师',
        meta: '广州 · 第 12 期',
        lessonCount: 4,
        totalDurationSeconds: 3600,
        enrolled: false,
        myEnrollmentId: null,
        enrollmentStatus: null,
        progressPercent: 0,
      ),
    ];
  }
}

void main() {
  test('course lesson parses locked state and progress', () {
    final lesson = CreatorCourseLesson.fromJson({
      'id': 7,
      'chapterTitle': '第一章',
      'title': '商品主图基础',
      'summary': '测试课时',
      'teacherName': '林老师',
      'durationSeconds': 120,
      'videoSource': 'URL',
      'videoSourceLabel': '外部链接',
      'videoUrl': null,
      'previewAllowed': false,
      'locked': true,
      'progressSeconds': 0,
      'completed': false,
      'sortOrder': 1,
    });
    expect(lesson.locked, isTrue);
    expect(lesson.videoUrl, isNull);
    expect(lesson.durationSeconds, 120);
    expect(lesson.progress, 0);
  });

  test('course summary computes normalized progress', () {
    const summary = CreatorCourseSummary(
      id: 2,
      courseNo: 'CRS-DEMO-ONLINE',
      title: '商品主图',
      subtitle: '课程副标题',
      type: 'ONLINE',
      typeLabel: '线上课程',
      coverUrl: null,
      teacherName: '林老师',
      meta: '4 节 · 林老师',
      lessonCount: 4,
      totalDurationSeconds: 600,
      enrolled: true,
      myEnrollmentId: 9,
      enrollmentStatus: '已报名',
      progressPercent: 35,
    );
    expect(summary.progress, closeTo(0.35, 0.0001));
  });

  testWidgets('course center renders backend course and removes prototype notice',
      (tester) async {
    final repository = _FakeCourseRepository();
    await tester.pumpWidget(
      MultiProvider(
        providers: [
          Provider<CreatorCourseRepository>.value(value: repository),
        ],
        child: MaterialApp(
          theme: AppTheme.light,
          home: const CourseCenterPage(),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('AI 电商创作训练营'), findsWidgets);
    expect(
      find.text('课程报名、签到和考核当前尚未接入真实后端，先作为原型页面展示。'),
      findsNothing,
    );
  });
}
