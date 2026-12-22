import 'package:flutter/foundation.dart';

DateTime? _date(Object? value) {
  if (value == null) return null;
  if (value is String) return DateTime.tryParse(value);
  if (value is num) return DateTime.fromMillisecondsSinceEpoch(value.toInt());
  return null;
}

int _int(Object? value, [int fallback = 0]) {
  if (value is num) return value.toInt();
  if (value is String) return int.tryParse(value) ?? fallback;
  return fallback;
}

int? _nullableInt(Object? value) {
  if (value == null) return null;
  if (value is num) return value.toInt();
  if (value is String) return int.tryParse(value);
  return null;
}

String _text(Object? value, [String fallback = '']) {
  return value == null ? fallback : value.toString();
}

String? _nullableText(Object? value) {
  if (value == null) return null;
  final text = value.toString();
  return text.isEmpty ? null : text;
}

bool _bool(Object? value) => value == true;

@immutable
class CreatorCourseSummary {
  const CreatorCourseSummary({
    required this.id,
    required this.courseNo,
    required this.title,
    required this.subtitle,
    required this.type,
    required this.typeLabel,
    required this.coverUrl,
    required this.teacherName,
    required this.meta,
    required this.lessonCount,
    required this.totalDurationSeconds,
    required this.enrolled,
    required this.myEnrollmentId,
    required this.enrollmentStatus,
    required this.progressPercent,
  });

  final int id;
  final String courseNo;
  final String title;
  final String subtitle;
  final String type;
  final String typeLabel;
  final String? coverUrl;
  final String? teacherName;
  final String meta;
  final int lessonCount;
  final int totalDurationSeconds;
  final bool enrolled;
  final int? myEnrollmentId;
  final String? enrollmentStatus;
  final int progressPercent;

  bool get isOffline => type == 'OFFLINE';
  double get progress => (progressPercent.clamp(0, 100)) / 100.0;

  factory CreatorCourseSummary.fromJson(Map<String, dynamic> json) {
    return CreatorCourseSummary(
      id: _int(json['id']),
      courseNo: _text(json['courseNo']),
      title: _text(json['title'], '未命名课程'),
      subtitle: _text(json['subtitle']),
      type: _text(json['type'], 'ONLINE'),
      typeLabel: _text(json['typeLabel'], '线上课程'),
      coverUrl: _nullableText(json['coverUrl']),
      teacherName: _nullableText(json['teacherName']),
      meta: _text(json['meta']),
      lessonCount: _int(json['lessonCount']),
      totalDurationSeconds: _int(json['totalDurationSeconds']),
      enrolled: _bool(json['enrolled']),
      myEnrollmentId: _nullableInt(json['myEnrollmentId']),
      enrollmentStatus: _nullableText(json['enrollmentStatus']),
      progressPercent: _int(json['progressPercent']),
    );
  }
}

@immutable
class CreatorCourseSession {
  const CreatorCourseSession({
    required this.id,
    required this.sessionNo,
    required this.city,
    required this.term,
    required this.startAt,
    required this.endAt,
    required this.address,
    required this.teacherName,
    required this.capacity,
    required this.enrolledCount,
    required this.remainingSeats,
    required this.status,
    required this.statusLabel,
    required this.checkinStartAt,
    required this.checkinEndAt,
    required this.enrolled,
    required this.myEnrollmentId,
  });

  final int id;
  final String sessionNo;
  final String city;
  final String term;
  final DateTime? startAt;
  final DateTime? endAt;
  final String address;
  final String? teacherName;
  final int capacity;
  final int enrolledCount;
  final int remainingSeats;
  final String status;
  final String statusLabel;
  final DateTime? checkinStartAt;
  final DateTime? checkinEndAt;
  final bool enrolled;
  final int? myEnrollmentId;

  bool get open => status == 'OPEN' && remainingSeats > 0;

  factory CreatorCourseSession.fromJson(Map<String, dynamic> json) {
    return CreatorCourseSession(
      id: _int(json['id']),
      sessionNo: _text(json['sessionNo']),
      city: _text(json['city']),
      term: _text(json['term']),
      startAt: _date(json['startAt']),
      endAt: _date(json['endAt']),
      address: _text(json['address']),
      teacherName: _nullableText(json['teacherName']),
      capacity: _int(json['capacity']),
      enrolledCount: _int(json['enrolledCount']),
      remainingSeats: _int(json['remainingSeats']),
      status: _text(json['status'], 'OPEN'),
      statusLabel: _text(json['statusLabel'], '可报名'),
      checkinStartAt: _date(json['checkinStartAt']),
      checkinEndAt: _date(json['checkinEndAt']),
      enrolled: _bool(json['enrolled']),
      myEnrollmentId: _nullableInt(json['myEnrollmentId']),
    );
  }
}

@immutable
class CreatorCourseLesson {
  const CreatorCourseLesson({
    required this.id,
    required this.chapterTitle,
    required this.title,
    required this.summary,
    required this.teacherName,
    required this.durationSeconds,
    required this.videoSource,
    required this.videoSourceLabel,
    required this.videoUrl,
    required this.coverUrl,
    required this.previewAllowed,
    required this.locked,
    required this.progressSeconds,
    required this.completed,
    required this.sortOrder,
  });

  final int id;
  final String? chapterTitle;
  final String title;
  final String summary;
  final String? teacherName;
  final int durationSeconds;
  final String videoSource;
  final String videoSourceLabel;
  final String? videoUrl;
  final String? coverUrl;
  final bool previewAllowed;
  final bool locked;
  final int progressSeconds;
  final bool completed;
  final int sortOrder;

  double get progress {
    if (completed) return 1;
    if (durationSeconds <= 0) return 0;
    return (progressSeconds / durationSeconds).clamp(0, 1).toDouble();
  }

  factory CreatorCourseLesson.fromJson(Map<String, dynamic> json) {
    return CreatorCourseLesson(
      id: _int(json['id']),
      chapterTitle: _nullableText(json['chapterTitle']),
      title: _text(json['title'], '未命名课时'),
      summary: _text(json['summary']),
      teacherName: _nullableText(json['teacherName']),
      durationSeconds: _int(json['durationSeconds']),
      videoSource: _text(json['videoSource'], 'URL'),
      videoSourceLabel: _text(json['videoSourceLabel'], '外部链接'),
      videoUrl: _nullableText(json['videoUrl']),
      coverUrl: _nullableText(json['coverUrl']),
      previewAllowed: _bool(json['previewAllowed']),
      locked: _bool(json['locked']),
      progressSeconds: _int(json['progressSeconds']),
      completed: _bool(json['completed']),
      sortOrder: _int(json['sortOrder']),
    );
  }
}

@immutable
class CreatorCourseEnrollment {
  const CreatorCourseEnrollment({
    required this.id,
    required this.enrollmentNo,
    required this.courseId,
    required this.courseTitle,
    required this.courseType,
    required this.courseTypeLabel,
    required this.coverUrl,
    required this.sessionId,
    required this.sessionCity,
    required this.sessionTerm,
    required this.sessionStartAt,
    required this.sessionEndAt,
    required this.sessionAddress,
    required this.status,
    required this.statusLabel,
    required this.enrolledAt,
    required this.checkedIn,
    required this.checkedInAt,
    required this.score,
    required this.passed,
    required this.assessmentComment,
    required this.assessedAt,
    required this.progressPercent,
    required this.nextLessonId,
  });

  final int id;
  final String enrollmentNo;
  final int courseId;
  final String courseTitle;
  final String courseType;
  final String courseTypeLabel;
  final String? coverUrl;
  final int? sessionId;
  final String? sessionCity;
  final String? sessionTerm;
  final DateTime? sessionStartAt;
  final DateTime? sessionEndAt;
  final String? sessionAddress;
  final String status;
  final String statusLabel;
  final DateTime? enrolledAt;
  final bool checkedIn;
  final DateTime? checkedInAt;
  final int? score;
  final bool? passed;
  final String? assessmentComment;
  final DateTime? assessedAt;
  final int progressPercent;
  final int? nextLessonId;

  bool get isOffline => courseType == 'OFFLINE';
  bool get hasAssessment => score != null;
  double get progress => (progressPercent.clamp(0, 100)) / 100.0;

  factory CreatorCourseEnrollment.fromJson(Map<String, dynamic> json) {
    return CreatorCourseEnrollment(
      id: _int(json['id']),
      enrollmentNo: _text(json['enrollmentNo']),
      courseId: _int(json['courseId']),
      courseTitle: _text(json['courseTitle'], '课程'),
      courseType: _text(json['courseType'], 'ONLINE'),
      courseTypeLabel: _text(json['courseTypeLabel'], '线上课程'),
      coverUrl: _nullableText(json['coverUrl']),
      sessionId: _nullableInt(json['sessionId']),
      sessionCity: _nullableText(json['sessionCity']),
      sessionTerm: _nullableText(json['sessionTerm']),
      sessionStartAt: _date(json['sessionStartAt']),
      sessionEndAt: _date(json['sessionEndAt']),
      sessionAddress: _nullableText(json['sessionAddress']),
      status: _text(json['status'], 'ENROLLED'),
      statusLabel: _text(json['statusLabel'], '已报名'),
      enrolledAt: _date(json['enrolledAt']),
      checkedIn: _bool(json['checkedIn']),
      checkedInAt: _date(json['checkedInAt']),
      score: _nullableInt(json['score']),
      passed: json['passed'] is bool ? json['passed'] as bool : null,
      assessmentComment: _nullableText(json['assessmentComment']),
      assessedAt: _date(json['assessedAt']),
      progressPercent: _int(json['progressPercent']),
      nextLessonId: _nullableInt(json['nextLessonId']),
    );
  }
}

@immutable
class CreatorCourseDetail {
  const CreatorCourseDetail({
    required this.id,
    required this.courseNo,
    required this.title,
    required this.subtitle,
    required this.description,
    required this.type,
    required this.typeLabel,
    required this.coverUrl,
    required this.teacherName,
    required this.teacherTitle,
    required this.teacherBio,
    required this.highlights,
    required this.passScore,
    required this.status,
    required this.statusLabel,
    required this.lessonCount,
    required this.totalDurationSeconds,
    required this.sessions,
    required this.lessons,
    required this.enrollment,
  });

  final int id;
  final String courseNo;
  final String title;
  final String subtitle;
  final String description;
  final String type;
  final String typeLabel;
  final String? coverUrl;
  final String? teacherName;
  final String? teacherTitle;
  final String? teacherBio;
  final List<String> highlights;
  final int passScore;
  final String status;
  final String statusLabel;
  final int lessonCount;
  final int totalDurationSeconds;
  final List<CreatorCourseSession> sessions;
  final List<CreatorCourseLesson> lessons;
  final CreatorCourseEnrollment? enrollment;

  bool get isOffline => type == 'OFFLINE';
  bool get enrolled => enrollment != null;

  factory CreatorCourseDetail.fromJson(Map<String, dynamic> json) {
    return CreatorCourseDetail(
      id: _int(json['id']),
      courseNo: _text(json['courseNo']),
      title: _text(json['title'], '未命名课程'),
      subtitle: _text(json['subtitle']),
      description: _text(json['description']),
      type: _text(json['type'], 'ONLINE'),
      typeLabel: _text(json['typeLabel'], '线上课程'),
      coverUrl: _nullableText(json['coverUrl']),
      teacherName: _nullableText(json['teacherName']),
      teacherTitle: _nullableText(json['teacherTitle']),
      teacherBio: _nullableText(json['teacherBio']),
      highlights: (json['highlights'] as List?)
              ?.whereType<String>()
              .toList() ??
          const [],
      passScore: _int(json['passScore'], 80),
      status: _text(json['status']),
      statusLabel: _text(json['statusLabel']),
      lessonCount: _int(json['lessonCount']),
      totalDurationSeconds: _int(json['totalDurationSeconds']),
      sessions: (json['sessions'] as List?)
              ?.whereType<Map>()
              .map((item) =>
                  CreatorCourseSession.fromJson(Map<String, dynamic>.from(item)))
              .toList() ??
          const [],
      lessons: (json['lessons'] as List?)
              ?.whereType<Map>()
              .map((item) =>
                  CreatorCourseLesson.fromJson(Map<String, dynamic>.from(item)))
              .toList() ??
          const [],
      enrollment: json['enrollment'] is Map
          ? CreatorCourseEnrollment.fromJson(
              Map<String, dynamic>.from(json['enrollment'] as Map))
          : null,
    );
  }
}

@immutable
class CreatorCourseProgress {
  const CreatorCourseProgress({
    required this.lessonId,
    required this.progressSeconds,
    required this.completed,
    required this.courseProgressPercent,
  });

  final int lessonId;
  final int progressSeconds;
  final bool completed;
  final int courseProgressPercent;

  factory CreatorCourseProgress.fromJson(Map<String, dynamic> json) {
    return CreatorCourseProgress(
      lessonId: _int(json['lessonId']),
      progressSeconds: _int(json['progressSeconds']),
      completed: _bool(json['completed']),
      courseProgressPercent: _int(json['courseProgressPercent']),
    );
  }
}
