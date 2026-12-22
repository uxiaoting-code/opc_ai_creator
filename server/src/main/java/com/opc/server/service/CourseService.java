package com.opc.server.service;

import com.opc.server.common.BizException;
import com.opc.server.common.ErrorCode;
import com.opc.server.dto.CourseDetailResponse;
import com.opc.server.dto.CourseEnrollmentCreateRequest;
import com.opc.server.dto.CourseEnrollmentResponse;
import com.opc.server.dto.CourseLessonResponse;
import com.opc.server.dto.CourseProgressRequest;
import com.opc.server.dto.CourseProgressResponse;
import com.opc.server.dto.CourseSessionResponse;
import com.opc.server.dto.CourseSummaryResponse;
import com.opc.server.entity.Course;
import com.opc.server.entity.CourseAssessment;
import com.opc.server.entity.CourseAttendance;
import com.opc.server.entity.CourseEnrollment;
import com.opc.server.entity.CourseLearningProgress;
import com.opc.server.entity.CourseLesson;
import com.opc.server.entity.CourseSession;
import com.opc.server.entity.enums.CourseEnrollmentStatus;
import com.opc.server.entity.enums.CourseSessionStatus;
import com.opc.server.entity.enums.CourseStatus;
import com.opc.server.entity.enums.CourseType;
import com.opc.server.repository.CourseAssessmentRepository;
import com.opc.server.repository.CourseAttendanceRepository;
import com.opc.server.repository.CourseEnrollmentRepository;
import com.opc.server.repository.CourseLearningProgressRepository;
import com.opc.server.repository.CourseLessonRepository;
import com.opc.server.repository.CourseRepository;
import com.opc.server.repository.CourseSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 用户端课程浏览、报名、课时解锁和学习进度服务。 */
@Service
public class CourseService {

    private static final String ENROLLMENT_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter SESSION_DATE = DateTimeFormatter.ofPattern("M月d日");

    private final CourseRepository courseRepository;
    private final CourseSessionRepository sessionRepository;
    private final CourseLessonRepository lessonRepository;
    private final CourseEnrollmentRepository enrollmentRepository;
    private final CourseAttendanceRepository attendanceRepository;
    private final CourseAssessmentRepository assessmentRepository;
    private final CourseLearningProgressRepository progressRepository;

    public CourseService(CourseRepository courseRepository,
                         CourseSessionRepository sessionRepository,
                         CourseLessonRepository lessonRepository,
                         CourseEnrollmentRepository enrollmentRepository,
                         CourseAttendanceRepository attendanceRepository,
                         CourseAssessmentRepository assessmentRepository,
                         CourseLearningProgressRepository progressRepository) {
        this.courseRepository = courseRepository;
        this.sessionRepository = sessionRepository;
        this.lessonRepository = lessonRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.attendanceRepository = attendanceRepository;
        this.assessmentRepository = assessmentRepository;
        this.progressRepository = progressRepository;
    }

    @Transactional(readOnly = true)
    public List<CourseSummaryResponse> listCourses(Long userId,
                                                   CourseType courseType,
                                                   String keyword,
                                                   boolean enrolledOnly) {
        List<Course> courses = courseRepository
                .findByStatusAndDeletedFalseOrderBySortOrderAscIdDesc(CourseStatus.PUBLISHED);
        String q = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<CourseSummaryResponse> result = new ArrayList<>();
        for (Course course : courses) {
            if (courseType != null && course.getCourseType() != courseType) {
                continue;
            }
            if (!q.isEmpty() && !matches(course, q)) {
                continue;
            }
            CourseEnrollment enrollment = latestEnrollment(userId, course.getId());
            if (enrolledOnly && enrollment == null) {
                continue;
            }
            result.add(toSummary(course, enrollment));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public CourseDetailResponse getCourseDetail(Long userId, Long courseId) {
        Course course = requirePublishedCourse(courseId);
        List<CourseLesson> lessons = lessonRepository
                .findByCourseIdAndDeletedFalseOrderBySortOrderAscIdAsc(courseId);
        List<CourseEnrollment> myEnrollments = enrollmentRepository
                .findByUserIdAndCourseIdAndStatusOrderByCreatedAtDescIdDesc(
                        userId, courseId, CourseEnrollmentStatus.ENROLLED);
        CourseEnrollment primary = chooseCourseEnrollment(course, myEnrollments);

        Map<Long, CourseEnrollment> bySession = new HashMap<>();
        for (CourseEnrollment enrollment : myEnrollments) {
            if (enrollment.getSessionId() != null) {
                bySession.putIfAbsent(enrollment.getSessionId(), enrollment);
            }
        }
        List<CourseSessionResponse> sessions = sessionRepository
                .findByCourseIdAndDeletedFalseOrderBySortOrderAscStartAtAscIdAsc(courseId)
                .stream()
                .map(session -> toSessionResponse(session, bySession.get(session.getId())))
                .toList();

        Map<Long, CourseLearningProgress> progress = progressMap(primary);
        boolean unlocked = primary != null;
        List<CourseLessonResponse> lessonResponses = lessons.stream()
                .map(lesson -> {
                    boolean lessonUnlocked = unlocked || Boolean.TRUE.equals(lesson.getPreviewAllowed());
                    CourseLearningProgress item = progress.get(lesson.getId());
                    return new CourseLessonResponse(
                            lesson.getId(),
                            lesson.getChapterTitle(),
                            lesson.getTitle(),
                            lesson.getSummary(),
                            lesson.getTeacherName(),
                            safeInt(lesson.getDurationSeconds()),
                            lesson.getVideoSource().name(),
                            lesson.getVideoSource().getLabel(),
                            lessonUnlocked ? clean(lesson.getVideoUrl()) : null,
                            lesson.getCoverUrl(),
                            Boolean.TRUE.equals(lesson.getPreviewAllowed()),
                            !lessonUnlocked,
                            item == null ? 0 : safeInt(item.getProgressSeconds()),
                            item != null && Boolean.TRUE.equals(item.getCompleted()),
                            safeInt(lesson.getSortOrder()));
                })
                .toList();

        int totalDuration = lessons.stream().mapToInt(item -> safeInt(item.getDurationSeconds())).sum();
        return new CourseDetailResponse(
                course.getId(),
                course.getCourseNo(),
                course.getTitle(),
                course.getSubtitle(),
                course.getDescription(),
                course.getCourseType().name(),
                course.getCourseType().getLabel(),
                course.getCoverUrl(),
                course.getTeacherName(),
                course.getTeacherTitle(),
                course.getTeacherBio(),
                safeList(course.getHighlights()),
                safeInt(course.getPassScore(), 80),
                course.getStatus().name(),
                course.getStatus().getLabel(),
                lessons.size(),
                totalDuration,
                sessions,
                lessonResponses,
                primary == null ? null : buildEnrollmentResponse(primary));
    }

    @Transactional
    public CourseEnrollmentResponse enroll(Long userId,
                                           Long courseId,
                                           CourseEnrollmentCreateRequest request) {
        Course course = requirePublishedCourse(courseId);
        Long sessionId = request == null ? null : request.sessionId();
        CourseEnrollment existing;
        if (course.getCourseType() == CourseType.ONLINE) {
            if (sessionId != null) {
                throw new BizException(ErrorCode.BAD_REQUEST, "线上课程不需要选择线下场次");
            }
            existing = enrollmentRepository
                    .findFirstByUserIdAndCourseIdAndSessionIdIsNullAndStatusOrderByCreatedAtDescIdDesc(
                            userId, courseId, CourseEnrollmentStatus.ENROLLED)
                    .orElse(null);
            if (existing != null) {
                return buildEnrollmentResponse(existing);
            }
            return buildEnrollmentResponse(saveEnrollment(userId, courseId, null));
        }

        if (sessionId == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请选择要报名的线下培训场次");
        }
        CourseSession session = sessionRepository.findByIdForUpdate(sessionId)
                .filter(item -> !Boolean.TRUE.equals(item.getDeleted()))
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "培训场次不存在"));
        if (!courseId.equals(session.getCourseId())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "场次不属于当前课程");
        }
        if (session.getStatus() != CourseSessionStatus.OPEN) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该场次当前不可报名");
        }
        existing = enrollmentRepository
                .findFirstByUserIdAndSessionIdAndStatusOrderByCreatedAtDescIdDesc(
                        userId, sessionId, CourseEnrollmentStatus.ENROLLED)
                .orElse(null);
        if (existing != null) {
            return buildEnrollmentResponse(existing);
        }
        long enrolled = enrollmentRepository.countBySessionIdAndStatus(
                sessionId, CourseEnrollmentStatus.ENROLLED);
        if (enrolled >= safeInt(session.getCapacity())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该场次名额已满");
        }
        return buildEnrollmentResponse(saveEnrollment(userId, courseId, sessionId));
    }

    @Transactional(readOnly = true)
    public List<CourseEnrollmentResponse> listMyEnrollments(Long userId) {
        return enrollmentRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId)
                .stream()
                .filter(item -> item.getStatus() == CourseEnrollmentStatus.ENROLLED)
                .map(this::buildEnrollmentResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public CourseEnrollmentResponse getEnrollment(Long userId, Long enrollmentId) {
        CourseEnrollment enrollment = enrollmentRepository.findByIdAndUserId(enrollmentId, userId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "报名记录不存在"));
        return buildEnrollmentResponse(enrollment);
    }

    @Transactional
    public CourseProgressResponse updateProgress(Long userId,
                                                 Long lessonId,
                                                 CourseProgressRequest request) {
        CourseLesson lesson = lessonRepository.findByIdAndDeletedFalse(lessonId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "课时不存在"));
        Course course = requirePublishedCourse(lesson.getCourseId());
        List<CourseEnrollment> enrollments = enrollmentRepository
                .findByUserIdAndCourseIdAndStatusOrderByCreatedAtDescIdDesc(
                        userId, course.getId(), CourseEnrollmentStatus.ENROLLED);
        CourseEnrollment enrollment = chooseCourseEnrollment(course, enrollments);
        if (enrollment == null) {
            throw BizException.forbidden("请先报名课程后再学习");
        }

        int duration = Math.max(0, safeInt(lesson.getDurationSeconds()));
        int seconds = Math.max(0, request == null || request.progressSeconds() == null
                ? 0 : request.progressSeconds());
        if (duration > 0) {
            seconds = Math.min(seconds, duration);
        }
        CourseLearningProgress progress = progressRepository
                .findByEnrollmentIdAndLessonId(enrollment.getId(), lessonId)
                .orElseGet(() -> CourseLearningProgress.builder()
                        .enrollmentId(enrollment.getId())
                        .userId(userId)
                        .lessonId(lessonId)
                        .progressSeconds(0)
                        .completed(false)
                        .build());
        boolean previousCompleted = Boolean.TRUE.equals(progress.getCompleted());
        boolean nearEnd = duration > 0 && seconds >= Math.ceil(duration * 0.9);
        boolean completed = previousCompleted
                || (request != null && Boolean.TRUE.equals(request.completed()))
                || nearEnd;
        progress.setProgressSeconds(seconds);
        progress.setCompleted(completed);
        progress.setLastViewedAt(LocalDateTime.now());
        progressRepository.save(progress);

        List<CourseLesson> lessons = lessonRepository
                .findByCourseIdAndDeletedFalseOrderBySortOrderAscIdAsc(course.getId());
        return new CourseProgressResponse(
                lessonId,
                seconds,
                completed,
                percent(enrollment.getId(), lessons));
    }

    /** 管理端复用：构造完整的用户报名响应。 */
    @Transactional(readOnly = true)
    public CourseEnrollmentResponse buildEnrollmentResponse(CourseEnrollment enrollment) {
        Course course = courseRepository.findById(enrollment.getCourseId()).orElse(null);
        CourseSession session = enrollment.getSessionId() == null ? null
                : sessionRepository.findById(enrollment.getSessionId()).orElse(null);
        CourseAttendance attendance = attendanceRepository
                .findByEnrollmentId(enrollment.getId()).orElse(null);
        CourseAssessment assessment = assessmentRepository
                .findByEnrollmentId(enrollment.getId()).orElse(null);
        List<CourseLesson> lessons = course == null ? List.of()
                : lessonRepository.findByCourseIdAndDeletedFalseOrderBySortOrderAscIdAsc(course.getId());
        Map<Long, CourseLearningProgress> progress = progressMap(enrollment);
        Long nextLessonId = lessons.stream()
                .filter(lesson -> {
                    CourseLearningProgress item = progress.get(lesson.getId());
                    return item == null || !Boolean.TRUE.equals(item.getCompleted());
                })
                .map(CourseLesson::getId)
                .findFirst()
                .orElse(null);

        return new CourseEnrollmentResponse(
                enrollment.getId(),
                enrollment.getEnrollmentNo(),
                enrollment.getCourseId(),
                course == null ? "课程" : course.getTitle(),
                course == null ? "" : course.getCourseType().name(),
                course == null ? "" : course.getCourseType().getLabel(),
                course == null ? null : course.getCoverUrl(),
                enrollment.getSessionId(),
                session == null ? null : session.getCity(),
                session == null ? null : session.getTerm(),
                session == null ? null : session.getStartAt(),
                session == null ? null : session.getEndAt(),
                session == null ? null : session.getAddress(),
                enrollment.getStatus().name(),
                enrollment.getStatus().getLabel(),
                enrollment.getCreatedAt(),
                attendance != null,
                attendance == null ? null : attendance.getCheckedInAt(),
                assessment == null ? null : assessment.getScore(),
                assessment == null ? null : assessment.getPassed(),
                assessment == null ? null : assessment.getComment(),
                assessment == null ? null : assessment.getAssessedAt(),
                percent(enrollment.getId(), lessons),
                nextLessonId);
    }

    private CourseEnrollment saveEnrollment(Long userId, Long courseId, Long sessionId) {
        String dedupe = sessionId == null
                ? "COURSE:" + userId + ":" + courseId
                : "SESSION:" + userId + ":" + sessionId;
        CourseEnrollment enrollment = CourseEnrollment.builder()
                .dedupeKey(dedupe)
                .enrollmentNo(nextEnrollmentNo())
                .userId(userId)
                .courseId(courseId)
                .sessionId(sessionId)
                .status(CourseEnrollmentStatus.ENROLLED)
                .build();
        return enrollmentRepository.save(enrollment);
    }

    private String nextEnrollmentNo() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder value = new StringBuilder("ENR-");
            for (int i = 0; i < 10; i++) {
                value.append(ENROLLMENT_ALPHABET.charAt(RANDOM.nextInt(ENROLLMENT_ALPHABET.length())));
            }
            String no = value.toString();
            if (!enrollmentRepository.existsByEnrollmentNo(no)) {
                return no;
            }
        }
        throw new BizException(ErrorCode.BAD_REQUEST, "无法生成报名凭证，请稍后重试");
    }

    private CourseSummaryResponse toSummary(Course course, CourseEnrollment enrollment) {
        List<CourseLesson> lessons = lessonRepository
                .findByCourseIdAndDeletedFalseOrderBySortOrderAscIdAsc(course.getId());
        List<CourseSession> sessions = sessionRepository
                .findByCourseIdAndDeletedFalseOrderBySortOrderAscStartAtAscIdAsc(course.getId());
        int totalDuration = lessons.stream().mapToInt(item -> safeInt(item.getDurationSeconds())).sum();
        String meta;
        if (course.getCourseType() == CourseType.OFFLINE && !sessions.isEmpty()) {
            CourseSession first = sessions.get(0);
            String date = first.getStartAt() == null ? "" : first.getStartAt().format(SESSION_DATE);
            meta = first.getCity() + " · " + first.getTerm() + (date.isBlank() ? "" : " · " + date);
        } else {
            meta = lessons.size() + " 节 · " + (hasText(course.getTeacherName()) ? course.getTeacherName() : "课程");
        }
        return new CourseSummaryResponse(
                course.getId(),
                course.getCourseNo(),
                course.getTitle(),
                course.getSubtitle(),
                course.getCourseType().name(),
                course.getCourseType().getLabel(),
                course.getCoverUrl(),
                course.getTeacherName(),
                meta,
                lessons.size(),
                totalDuration,
                enrollment != null,
                enrollment == null ? null : enrollment.getId(),
                enrollment == null ? null : enrollment.getStatus().getLabel(),
                enrollment == null ? 0 : percent(enrollment.getId(), lessons));
    }

    private CourseSessionResponse toSessionResponse(CourseSession session, CourseEnrollment enrollment) {
        long enrolled = enrollmentRepository.countBySessionIdAndStatus(
                session.getId(), CourseEnrollmentStatus.ENROLLED);
        int capacity = safeInt(session.getCapacity());
        return new CourseSessionResponse(
                session.getId(),
                session.getSessionNo(),
                session.getCity(),
                session.getTerm(),
                session.getStartAt(),
                session.getEndAt(),
                session.getAddress(),
                session.getTeacherName(),
                capacity,
                enrolled,
                (int) Math.max(0, capacity - enrolled),
                session.getStatus().name(),
                session.getStatus().getLabel(),
                session.getCheckinStartAt(),
                session.getCheckinEndAt(),
                enrollment != null,
                enrollment == null ? null : enrollment.getId());
    }

    private CourseEnrollment latestEnrollment(Long userId, Long courseId) {
        return enrollmentRepository
                .findByUserIdAndCourseIdAndStatusOrderByCreatedAtDescIdDesc(
                        userId, courseId, CourseEnrollmentStatus.ENROLLED)
                .stream()
                .findFirst()
                .orElse(null);
    }

    private CourseEnrollment chooseCourseEnrollment(Course course, List<CourseEnrollment> enrollments) {
        if (enrollments == null || enrollments.isEmpty()) {
            return null;
        }
        if (course.getCourseType() == CourseType.ONLINE) {
            return enrollments.stream()
                    .filter(item -> item.getSessionId() == null)
                    .findFirst()
                    .orElse(null);
        }
        return enrollments.get(0);
    }

    private Course requirePublishedCourse(Long courseId) {
        Course course = courseRepository.findByIdAndDeletedFalse(courseId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "课程不存在"));
        if (course.getStatus() != CourseStatus.PUBLISHED) {
            throw new BizException(ErrorCode.BAD_REQUEST, "课程已下架");
        }
        return course;
    }

    private boolean matches(Course course, String q) {
        return contains(course.getTitle(), q)
                || contains(course.getSubtitle(), q)
                || contains(course.getTeacherName(), q)
                || contains(course.getDescription(), q);
    }

    private boolean contains(String value, String q) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(q);
    }

    private Map<Long, CourseLearningProgress> progressMap(CourseEnrollment enrollment) {
        if (enrollment == null) return Map.of();
        Map<Long, CourseLearningProgress> map = new HashMap<>();
        for (CourseLearningProgress item : progressRepository.findByEnrollmentId(enrollment.getId())) {
            map.put(item.getLessonId(), item);
        }
        return map;
    }

    private int percent(Long enrollmentId, List<CourseLesson> lessons) {
        if (enrollmentId == null || lessons == null || lessons.isEmpty()) {
            return 0;
        }
        Map<Long, CourseLearningProgress> map = new HashMap<>();
        for (CourseLearningProgress item : progressRepository.findByEnrollmentId(enrollmentId)) {
            map.put(item.getLessonId(), item);
        }
        long total = 0;
        long watched = 0;
        long completedCount = 0;
        for (CourseLesson lesson : lessons) {
            int duration = Math.max(0, safeInt(lesson.getDurationSeconds()));
            CourseLearningProgress item = map.get(lesson.getId());
            int progress = item == null ? 0 : Math.max(0, safeInt(item.getProgressSeconds()));
            if (item != null && Boolean.TRUE.equals(item.getCompleted())) {
                completedCount++;
            }
            if (duration > 0) {
                total += duration;
                watched += Math.min(progress, duration);
            }
        }
        if (total > 0) {
            return (int) Math.round(watched * 100.0 / total);
        }
        return (int) Math.round(completedCount * 100.0 / lessons.size());
    }

    private static List<String> safeList(List<String> values) {
        return values == null ? List.of() : values.stream().filter(CourseService::hasText).toList();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String clean(String value) {
        return hasText(value) ? value.trim() : null;
    }

    private static int safeInt(Integer value) {
        return value == null ? 0 : value;
    }

    private static int safeInt(Integer value, int fallback) {
        return value == null ? fallback : value;
    }
}
