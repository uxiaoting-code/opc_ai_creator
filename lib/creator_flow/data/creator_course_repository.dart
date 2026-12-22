import '../../core/config/app_config.dart';
import '../../core/network/api_client.dart';
import '../../core/network/api_exception.dart';
import '../models/creator_course.dart';

/// 用户端课程中心数据源。
class CreatorCourseRepository {
  CreatorCourseRepository(this._api);

  final ApiClient _api;

  Future<List<CreatorCourseSummary>> fetchCourses({
    String? type,
    String? keyword,
    bool enrolledOnly = false,
  }) async {
    final query = <String, dynamic>{};
    if (type != null && type.isNotEmpty) query['type'] = type;
    if (keyword != null && keyword.trim().isNotEmpty) {
      query['keyword'] = keyword.trim();
    }
    if (enrolledOnly) query['enrolledOnly'] = true;
    final data = await _api.get<List<CreatorCourseSummary>>(
      ApiEndpoints.courses,
      query: query.isEmpty ? null : query,
      parser: (value) {
        if (value is! List) return const [];
        return value
            .whereType<Map>()
            .map((item) => CreatorCourseSummary.fromJson(
                  Map<String, dynamic>.from(item),
                ))
            .toList();
      },
    );
    return data ?? const [];
  }

  Future<CreatorCourseDetail> fetchCourse(int courseId) async {
    final data = await _api.get<Map<String, dynamic>>(
      ApiEndpoints.courseDetail(courseId),
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    if (data == null) {
      throw const ApiException(message: '课程详情为空');
    }
    return CreatorCourseDetail.fromJson(data);
  }

  Future<CreatorCourseEnrollment> enroll(
    int courseId, {
    int? sessionId,
  }) async {
    final data = await _api.post<Map<String, dynamic>>(
      ApiEndpoints.courseEnroll(courseId),
      body: sessionId == null ? <String, dynamic>{} : {'sessionId': sessionId},
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    if (data == null) {
      throw const ApiException(message: '报名结果为空');
    }
    return CreatorCourseEnrollment.fromJson(data);
  }

  Future<List<CreatorCourseEnrollment>> fetchEnrollments() async {
    final data = await _api.get<List<CreatorCourseEnrollment>>(
      ApiEndpoints.courseEnrollments,
      parser: (value) {
        if (value is! List) return const [];
        return value
            .whereType<Map>()
            .map((item) => CreatorCourseEnrollment.fromJson(
                  Map<String, dynamic>.from(item),
                ))
            .toList();
      },
    );
    return data ?? const [];
  }

  Future<CreatorCourseEnrollment> fetchEnrollment(int enrollmentId) async {
    final data = await _api.get<Map<String, dynamic>>(
      ApiEndpoints.courseEnrollment(enrollmentId),
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    if (data == null) {
      throw const ApiException(message: '报名记录为空');
    }
    return CreatorCourseEnrollment.fromJson(data);
  }

  Future<CreatorCourseProgress> updateProgress(
    int lessonId, {
    required int progressSeconds,
    bool completed = false,
  }) async {
    final data = await _api.put<Map<String, dynamic>>(
      ApiEndpoints.courseLessonProgress(lessonId),
      body: {
        'progressSeconds': progressSeconds,
        'completed': completed,
      },
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    if (data == null) {
      throw const ApiException(message: '学习进度保存失败');
    }
    return CreatorCourseProgress.fromJson(data);
  }
}
