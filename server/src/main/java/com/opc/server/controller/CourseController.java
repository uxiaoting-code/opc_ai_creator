package com.opc.server.controller;

import com.opc.server.common.Result;
import com.opc.server.dto.CourseDetailResponse;
import com.opc.server.dto.CourseEnrollmentCreateRequest;
import com.opc.server.dto.CourseEnrollmentResponse;
import com.opc.server.dto.CourseProgressRequest;
import com.opc.server.dto.CourseProgressResponse;
import com.opc.server.dto.CourseSummaryResponse;
import com.opc.server.entity.enums.CourseType;
import com.opc.server.security.UserContext;
import com.opc.server.service.CourseService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 用户端课程中心真实接口。 */
@RestController
@RequestMapping("/api/courses")
public class CourseController {

    private final CourseService courseService;

    public CourseController(CourseService courseService) {
        this.courseService = courseService;
    }

    @GetMapping
    public Result<List<CourseSummaryResponse>> list(
            @RequestParam(required = false) CourseType type,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "false") boolean enrolledOnly) {
        return Result.success(courseService.listCourses(
                UserContext.require(), type, keyword, enrolledOnly));
    }

    @GetMapping("/enrollments")
    public Result<List<CourseEnrollmentResponse>> myEnrollments() {
        return Result.success(courseService.listMyEnrollments(UserContext.require()));
    }

    @GetMapping("/enrollments/{enrollmentId}")
    public Result<CourseEnrollmentResponse> enrollment(@PathVariable Long enrollmentId) {
        return Result.success(courseService.getEnrollment(UserContext.require(), enrollmentId));
    }

    @GetMapping("/{courseId}")
    public Result<CourseDetailResponse> detail(@PathVariable Long courseId) {
        return Result.success(courseService.getCourseDetail(UserContext.require(), courseId));
    }

    @PostMapping("/{courseId}/enrollments")
    public Result<CourseEnrollmentResponse> enroll(
            @PathVariable Long courseId,
            @RequestBody(required = false) CourseEnrollmentCreateRequest request) {
        return Result.success(courseService.enroll(UserContext.require(), courseId, request), "报名成功");
    }

    @PutMapping("/lessons/{lessonId}/progress")
    public Result<CourseProgressResponse> progress(
            @PathVariable Long lessonId,
            @Valid @RequestBody CourseProgressRequest request) {
        return Result.success(courseService.updateProgress(
                UserContext.require(), lessonId, request));
    }
}
