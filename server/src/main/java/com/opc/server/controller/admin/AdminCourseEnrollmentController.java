package com.opc.server.controller.admin;

import com.opc.server.common.PageResult;
import com.opc.server.common.Result;
import com.opc.server.dto.AdminCourseEnrollmentResponse;
import com.opc.server.dto.CourseAssessmentRequest;
import com.opc.server.dto.CourseCheckInRequest;
import com.opc.server.entity.enums.CourseEnrollmentStatus;
import com.opc.server.security.UserContext;
import com.opc.server.service.AdminCourseService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端课程报名、签到和考核接口。 */
@RestController
@RequestMapping("/api/admin/course-enrollments")
public class AdminCourseEnrollmentController {

    private final AdminCourseService adminCourseService;

    public AdminCourseEnrollmentController(AdminCourseService adminCourseService) {
        this.adminCourseService = adminCourseService;
    }

    @GetMapping
    public Result<PageResult<AdminCourseEnrollmentResponse>> list(
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) CourseEnrollmentStatus status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(adminCourseService.listEnrollments(
                courseId, sessionId, status, page, pageSize));
    }

    @PostMapping("/check-in")
    public Result<AdminCourseEnrollmentResponse> checkIn(
            @Valid @RequestBody CourseCheckInRequest request) {
        return Result.success(
                adminCourseService.checkIn(UserContext.require(), request), "签到成功");
    }

    @PutMapping("/{enrollmentId}/assessment")
    public Result<AdminCourseEnrollmentResponse> assess(
            @PathVariable Long enrollmentId,
            @Valid @RequestBody CourseAssessmentRequest request) {
        return Result.success(
                adminCourseService.assess(UserContext.require(), enrollmentId, request), "考核结果已保存");
    }
}
