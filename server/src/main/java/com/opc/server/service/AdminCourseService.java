package com.opc.server.service;

import com.opc.server.common.BizException;
import com.opc.server.common.ErrorCode;
import com.opc.server.common.PageResult;
import com.opc.server.config.StorageProperties;
import com.opc.server.dto.AdminCourseLessonRequest;
import com.opc.server.dto.AdminCourseLessonResponse;
import com.opc.server.dto.AdminCourseRequest;
import com.opc.server.dto.AdminCourseResponse;
import com.opc.server.dto.AdminCourseSessionRequest;
import com.opc.server.dto.AdminCourseSessionResponse;
import com.opc.server.dto.AdminCourseEnrollmentResponse;
import com.opc.server.dto.CourseAssessmentRequest;
import com.opc.server.dto.CourseCheckInRequest;
import com.opc.server.dto.CourseMediaUploadResponse;
import com.opc.server.entity.Course;
import com.opc.server.entity.CourseAssessment;
import com.opc.server.entity.CourseAttendance;
import com.opc.server.entity.CourseEnrollment;
import com.opc.server.entity.CourseLesson;
import com.opc.server.entity.CourseSession;
import com.opc.server.entity.User;
import com.opc.server.entity.enums.CourseEnrollmentStatus;
import com.opc.server.entity.enums.CourseSessionStatus;
import com.opc.server.entity.enums.CourseStatus;
import com.opc.server.entity.enums.CourseType;
import com.opc.server.entity.enums.CourseVideoSource;
import com.opc.server.repository.CourseAssessmentRepository;
import com.opc.server.repository.CourseAttendanceRepository;
import com.opc.server.repository.CourseEnrollmentRepository;
import com.opc.server.repository.CourseLessonRepository;
import com.opc.server.repository.CourseRepository;
import com.opc.server.repository.CourseSessionRepository;
import com.opc.server.repository.UserRepository;
import com.opc.server.storage.FileStorageService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 管理端课程、场次、课时、报名核验与考核服务。 */
@Service
public class AdminCourseService {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CourseRepository courseRepository;
    private final CourseSessionRepository sessionRepository;
    private final CourseLessonRepository lessonRepository;
    private final CourseEnrollmentRepository enrollmentRepository;
    private final CourseAttendanceRepository attendanceRepository;
    private final CourseAssessmentRepository assessmentRepository;
    private final UserRepository userRepository;
    private final FileStorageService storage;
    private final StorageProperties storageProperties;

    public AdminCourseService(CourseRepository courseRepository,
                              CourseSessionRepository sessionRepository,
                              CourseLessonRepository lessonRepository,
                              CourseEnrollmentRepository enrollmentRepository,
                              CourseAttendanceRepository attendanceRepository,
                              CourseAssessmentRepository assessmentRepository,
                              UserRepository userRepository,
                              FileStorageService storage,
                              StorageProperties storageProperties) {
        this.courseRepository = courseRepository;
        this.sessionRepository = sessionRepository;
        this.lessonRepository = lessonRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.attendanceRepository = attendanceRepository;
        this.assessmentRepository = assessmentRepository;
        this.userRepository = userRepository;
        this.storage = storage;
        this.storageProperties = storageProperties;
    }

    @Transactional(readOnly = true)
    public List<AdminCourseResponse> listCourses() {
        return courseRepository.findByDeletedFalseOrderBySortOrderAscIdDesc()
                .stream()
                .map(this::toCourseResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public AdminCourseResponse getCourse(Long id) {
        return toCourseResponse(requireCourse(id));
    }

    @Transactional
    public AdminCourseResponse createCourse(AdminCourseRequest request) {
        Course course = Course.builder()
                .courseNo(nextCourseNo())
                .title(request.title().trim())
                .subtitle(clean(request.subtitle()))
                .description(clean(request.description()))
                .courseType(request.courseType())
                .coverUrl(clean(request.coverUrl()))
                .teacherName(clean(request.teacherName()))
                .teacherTitle(clean(request.teacherTitle()))
                .teacherBio(clean(request.teacherBio()))
                .highlights(safeHighlights(request.highlights()))
                .passScore(request.passScore() == null ? 80 : request.passScore())
                .status(request.status())
                .sortOrder(request.sortOrder() == null ? 0 : request.sortOrder())
                .deleted(false)
                .build();
        return toCourseResponse(courseRepository.save(course));
    }

    @Transactional
    public AdminCourseResponse updateCourse(Long id, AdminCourseRequest request) {
        Course course = requireCourse(id);
        course.setTitle(request.title().trim());
        course.setSubtitle(clean(request.subtitle()));
        course.setDescription(clean(request.description()));
        course.setCourseType(request.courseType());
        course.setCoverUrl(clean(request.coverUrl()));
        course.setTeacherName(clean(request.teacherName()));
        course.setTeacherTitle(clean(request.teacherTitle()));
        course.setTeacherBio(clean(request.teacherBio()));
        course.setHighlights(safeHighlights(request.highlights()));
        course.setPassScore(request.passScore() == null ? 80 : request.passScore());
        course.setStatus(request.status());
        course.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        return toCourseResponse(courseRepository.save(course));
    }

    @Transactional
    public void deleteCourse(Long id) {
        Course course = requireCourse(id);
        if (enrollmentRepository.existsByCourseIdAndStatus(id, CourseEnrollmentStatus.ENROLLED)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "课程已有报名记录，不能删除，请改为归档");
        }
        course.setDeleted(true);
        courseRepository.save(course);
    }

    @Transactional
    public AdminCourseSessionResponse createSession(Long courseId, AdminCourseSessionRequest request) {
        Course course = requireCourse(courseId);
        if (course.getCourseType() != CourseType.OFFLINE) {
            throw new BizException(ErrorCode.BAD_REQUEST, "只有线下培训课程可以添加场次");
        }
        validateSessionTimes(request);
        CourseSession session = CourseSession.builder()
                .courseId(courseId)
                .sessionNo(nextSessionNo())
                .city(request.city().trim())
                .term(request.term().trim())
                .startAt(request.startAt())
                .endAt(request.endAt())
                .address(request.address().trim())
                .teacherName(clean(request.teacherName()))
                .capacity(request.capacity())
                .checkinStartAt(request.checkinStartAt())
                .checkinEndAt(request.checkinEndAt())
                .status(request.status())
                .sortOrder(request.sortOrder() == null ? 0 : request.sortOrder())
                .deleted(false)
                .build();
        return toSessionResponse(sessionRepository.save(session));
    }

    @Transactional
    public AdminCourseSessionResponse updateSession(Long sessionId, AdminCourseSessionRequest request) {
        CourseSession session = requireSession(sessionId);
        Course course = requireCourse(session.getCourseId());
        if (course.getCourseType() != CourseType.OFFLINE) {
            throw new BizException(ErrorCode.BAD_REQUEST, "线上课程没有线下场次");
        }
        validateSessionTimes(request);
        session.setCity(request.city().trim());
        session.setTerm(request.term().trim());
        session.setStartAt(request.startAt());
        session.setEndAt(request.endAt());
        session.setAddress(request.address().trim());
        session.setTeacherName(clean(request.teacherName()));
        session.setCapacity(request.capacity());
        session.setCheckinStartAt(request.checkinStartAt());
        session.setCheckinEndAt(request.checkinEndAt());
        session.setStatus(request.status());
        session.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        return toSessionResponse(sessionRepository.save(session));
    }

    @Transactional
    public void deleteSession(Long sessionId) {
        CourseSession session = requireSession(sessionId);
        if (enrollmentRepository.existsBySessionIdAndStatus(sessionId, CourseEnrollmentStatus.ENROLLED)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该场次已有报名记录，不能删除，可改为关闭");
        }
        session.setDeleted(true);
        sessionRepository.save(session);
    }

    @Transactional
    public AdminCourseLessonResponse createLesson(Long courseId, AdminCourseLessonRequest request) {
        Course course = requireCourse(courseId);
        validateVideo(request.videoSource(), request.videoUrl());
        CourseLesson lesson = CourseLesson.builder()
                .courseId(course.getId())
                .chapterTitle(clean(request.chapterTitle()))
                .title(request.title().trim())
                .summary(clean(request.summary()))
                .teacherName(clean(request.teacherName()))
                .durationSeconds(request.durationSeconds() == null ? 0 : request.durationSeconds())
                .videoSource(request.videoSource())
                .videoUrl(clean(request.videoUrl()))
                .coverUrl(clean(request.coverUrl()))
                .previewAllowed(Boolean.TRUE.equals(request.previewAllowed()))
                .sortOrder(request.sortOrder() == null ? 0 : request.sortOrder())
                .deleted(false)
                .build();
        return toLessonResponse(lessonRepository.save(lesson));
    }

    @Transactional
    public AdminCourseLessonResponse updateLesson(Long lessonId, AdminCourseLessonRequest request) {
        CourseLesson lesson = requireLesson(lessonId);
        validateVideo(request.videoSource(), request.videoUrl());
        lesson.setChapterTitle(clean(request.chapterTitle()));
        lesson.setTitle(request.title().trim());
        lesson.setSummary(clean(request.summary()));
        lesson.setTeacherName(clean(request.teacherName()));
        lesson.setDurationSeconds(request.durationSeconds() == null ? 0 : request.durationSeconds());
        lesson.setVideoSource(request.videoSource());
        lesson.setVideoUrl(clean(request.videoUrl()));
        lesson.setCoverUrl(clean(request.coverUrl()));
        lesson.setPreviewAllowed(Boolean.TRUE.equals(request.previewAllowed()));
        lesson.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        return toLessonResponse(lessonRepository.save(lesson));
    }

    @Transactional
    public void deleteLesson(Long lessonId) {
        CourseLesson lesson = requireLesson(lessonId);
        lesson.setDeleted(true);
        lessonRepository.save(lesson);
    }

    public CourseMediaUploadResponse uploadMedia(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.FILE_EMPTY, "请选择视频文件");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        int dot = original.lastIndexOf('.');
        String ext = dot >= 0 ? original.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        if (!ext.equals("mp4") && !ext.equals("webm")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "课程视频仅支持 MP4 或 WebM");
        }
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!contentType.isBlank() && !contentType.startsWith("video/")
                && !contentType.equals("application/octet-stream")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传文件不是有效的视频类型");
        }
        if (file.getSize() > storageProperties.getMaxVideoSize()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "课程视频不能超过 100MB");
        }
        Path target = storage.allocateFile("course", ext);
        try {
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
            return new CourseMediaUploadResponse(storage.publicUrlOf(target), "video/" + ext, file.getSize());
        } catch (IOException e) {
            storage.deleteQuietly(target);
            throw new BizException(ErrorCode.FILE_SAVE_FAILED, "课程视频保存失败");
        }
    }

    @Transactional(readOnly = true)
    public PageResult<AdminCourseEnrollmentResponse> listEnrollments(
            Long courseId,
            Long sessionId,
            CourseEnrollmentStatus status,
            int page,
            int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(100, pageSize));
        Page<CourseEnrollment> result = enrollmentRepository.search(
                courseId, sessionId, status, PageRequest.of(safePage - 1, safeSize));
        return PageResult.from(result, this::toAdminEnrollment);
    }

    @Transactional
    public AdminCourseEnrollmentResponse checkIn(Long adminUserId, CourseCheckInRequest request) {
        String code = request.credentialCode().trim().toUpperCase(Locale.ROOT);
        CourseEnrollment enrollment = enrollmentRepository.findByEnrollmentNo(code)
                .filter(item -> item.getStatus() == CourseEnrollmentStatus.ENROLLED)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "未找到对应的报名凭证"));
        if (enrollment.getSessionId() == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "线上课程无需签到");
        }
        CourseSession session = requireSession(enrollment.getSessionId());
        if (session.getStatus() == CourseSessionStatus.CANCELLED) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该场次已取消，不能签到");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime start = session.getCheckinStartAt() != null
                ? session.getCheckinStartAt() : session.getStartAt().minusHours(2);
        LocalDateTime end = session.getCheckinEndAt() != null
                ? session.getCheckinEndAt() : session.getEndAt().plusHours(2);
        if (now.isBefore(start) || now.isAfter(end)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "当前不在签到时间范围内");
        }
        CourseAttendance attendance = attendanceRepository.findByEnrollmentId(enrollment.getId())
                .orElseGet(() -> attendanceRepository.save(CourseAttendance.builder()
                        .enrollmentId(enrollment.getId())
                        .userId(enrollment.getUserId())
                        .sessionId(session.getId())
                        .checkedInAt(now)
                        .checkedInBy(adminUserId)
                        .method("CODE")
                        .build()));
        return toAdminEnrollment(enrollment);
    }

    @Transactional
    public AdminCourseEnrollmentResponse assess(Long adminUserId,
                                                Long enrollmentId,
                                                CourseAssessmentRequest request) {
        CourseEnrollment enrollment = enrollmentRepository.findById(enrollmentId)
                .filter(item -> item.getStatus() == CourseEnrollmentStatus.ENROLLED)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "报名记录不存在"));
        Course course = courseRepository.findById(enrollment.getCourseId())
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "课程不存在"));
        if (course.getCourseType() == CourseType.OFFLINE
                && !attendanceRepository.existsByEnrollmentId(enrollment.getId())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "线下课程必须先签到才能录入考核结果");
        }
        int score = request.score();
        boolean passed = score >= (course.getPassScore() == null ? 80 : course.getPassScore());
        CourseAssessment assessment = assessmentRepository.findByEnrollmentId(enrollment.getId())
                .orElseGet(() -> CourseAssessment.builder()
                        .enrollmentId(enrollment.getId())
                        .userId(enrollment.getUserId())
                        .courseId(course.getId())
                        .build());
        assessment.setScore(score);
        assessment.setPassed(passed);
        assessment.setComment(clean(request.comment()));
        assessment.setAssessedBy(adminUserId);
        assessment.setAssessedAt(LocalDateTime.now());
        assessmentRepository.save(assessment);
        return toAdminEnrollment(enrollment);
    }

    private AdminCourseResponse toCourseResponse(Course course) {
        List<AdminCourseSessionResponse> sessions = sessionRepository
                .findByCourseIdAndDeletedFalseOrderBySortOrderAscStartAtAscIdAsc(course.getId())
                .stream().map(this::toSessionResponse).toList();
        List<AdminCourseLessonResponse> lessons = lessonRepository
                .findByCourseIdAndDeletedFalseOrderBySortOrderAscIdAsc(course.getId())
                .stream().map(this::toLessonResponse).toList();
        return new AdminCourseResponse(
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
                course.getHighlights() == null ? List.of() : course.getHighlights(),
                course.getPassScore() == null ? 80 : course.getPassScore(),
                course.getStatus().name(),
                course.getStatus().getLabel(),
                course.getSortOrder() == null ? 0 : course.getSortOrder(),
                lessons.size(),
                sessions.size(),
                sessions,
                lessons);
    }

    private AdminCourseSessionResponse toSessionResponse(CourseSession session) {
        long enrolled = enrollmentRepository.countBySessionIdAndStatus(
                session.getId(), CourseEnrollmentStatus.ENROLLED);
        int capacity = session.getCapacity() == null ? 0 : session.getCapacity();
        return new AdminCourseSessionResponse(
                session.getId(), session.getSessionNo(), session.getCity(), session.getTerm(),
                session.getStartAt(), session.getEndAt(), session.getAddress(), session.getTeacherName(),
                capacity, enrolled, (int) Math.max(0, capacity - enrolled),
                session.getStatus().name(), session.getStatus().getLabel(),
                session.getCheckinStartAt(), session.getCheckinEndAt(),
                session.getSortOrder() == null ? 0 : session.getSortOrder());
    }

    private AdminCourseLessonResponse toLessonResponse(CourseLesson lesson) {
        return new AdminCourseLessonResponse(
                lesson.getId(), lesson.getChapterTitle(), lesson.getTitle(), lesson.getSummary(),
                lesson.getTeacherName(), lesson.getDurationSeconds() == null ? 0 : lesson.getDurationSeconds(),
                lesson.getVideoSource().name(), lesson.getVideoSource().getLabel(),
                lesson.getVideoUrl(), lesson.getCoverUrl(),
                Boolean.TRUE.equals(lesson.getPreviewAllowed()),
                lesson.getSortOrder() == null ? 0 : lesson.getSortOrder());
    }

    private AdminCourseEnrollmentResponse toAdminEnrollment(CourseEnrollment enrollment) {
        User user = userRepository.findByIdAndDeletedFalse(enrollment.getUserId()).orElse(null);
        Course course = courseRepository.findById(enrollment.getCourseId()).orElse(null);
        CourseSession session = enrollment.getSessionId() == null ? null
                : sessionRepository.findById(enrollment.getSessionId()).orElse(null);
        CourseAttendance attendance = attendanceRepository
                .findByEnrollmentId(enrollment.getId()).orElse(null);
        CourseAssessment assessment = assessmentRepository
                .findByEnrollmentId(enrollment.getId()).orElse(null);
        return new AdminCourseEnrollmentResponse(
                enrollment.getId(), enrollment.getEnrollmentNo(), enrollment.getUserId(),
                user == null ? null : user.getUsername(), user == null ? null : user.getNickname(),
                enrollment.getCourseId(), course == null ? null : course.getTitle(),
                enrollment.getSessionId(), session == null ? null : session.getCity(),
                session == null ? null : session.getTerm(),
                enrollment.getStatus().name(), enrollment.getStatus().getLabel(), enrollment.getCreatedAt(),
                attendance != null, attendance == null ? null : attendance.getCheckedInAt(),
                assessment == null ? null : assessment.getScore(),
                assessment == null ? null : assessment.getPassed(),
                assessment == null ? null : assessment.getComment(),
                assessment == null ? null : assessment.getAssessedAt());
    }

    private Course requireCourse(Long id) {
        return courseRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "课程不存在"));
    }

    private CourseSession requireSession(Long id) {
        return sessionRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "培训场次不存在"));
    }

    private CourseLesson requireLesson(Long id) {
        return lessonRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "课时不存在"));
    }

    private void validateSessionTimes(AdminCourseSessionRequest request) {
        if (!request.endAt().isAfter(request.startAt())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "场次结束时间必须晚于开始时间");
        }
        if (request.checkinStartAt() != null && request.checkinEndAt() != null
                && request.checkinEndAt().isBefore(request.checkinStartAt())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "签到结束时间不能早于开始时间");
        }
    }

    private void validateVideo(CourseVideoSource source, String url) {
        String value = clean(url);
        if (value == null) return;
        if (source == CourseVideoSource.UPLOAD) {
            if (!value.startsWith("/upload/")) {
                throw new BizException(ErrorCode.BAD_REQUEST, "上传视频地址必须以 /upload/ 开头");
            }
        } else if (!value.startsWith("http://") && !value.startsWith("https://")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "外部视频地址必须以 http:// 或 https:// 开头");
        }
    }

    private String nextCourseNo() {
        for (int i = 0; i < 20; i++) {
            String no = "CRS-" + random(8);
            if (!courseRepository.existsByCourseNo(no)) return no;
        }
        throw new BizException(ErrorCode.BAD_REQUEST, "课程编号生成失败");
    }

    private String nextSessionNo() {
        for (int i = 0; i < 20; i++) {
            String no = "SES-" + random(8);
            if (!sessionRepository.existsBySessionNo(no)) return no;
        }
        throw new BizException(ErrorCode.BAD_REQUEST, "场次编号生成失败");
    }

    private static String random(int length) {
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            builder.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return builder.toString();
    }

    private static List<String> safeHighlights(List<String> values) {
        if (values == null) return new ArrayList<>();
        return values.stream()
                .filter(item -> item != null && !item.isBlank())
                .map(String::trim)
                .toList();
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
