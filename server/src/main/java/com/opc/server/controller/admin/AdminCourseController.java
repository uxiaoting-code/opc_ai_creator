package com.opc.server.controller.admin;

import com.opc.server.common.Result;
import com.opc.server.dto.AdminCourseLessonRequest;
import com.opc.server.dto.AdminCourseLessonResponse;
import com.opc.server.dto.AdminCourseRequest;
import com.opc.server.dto.AdminCourseResponse;
import com.opc.server.dto.AdminCourseSessionRequest;
import com.opc.server.dto.AdminCourseSessionResponse;
import com.opc.server.dto.CourseMediaUploadResponse;
import com.opc.server.service.AdminCourseService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** 管理端课程、场次、课时与视频上传接口。 */
@RestController
@RequestMapping("/api/admin/courses")
public class AdminCourseController {

    private final AdminCourseService adminCourseService;

    public AdminCourseController(AdminCourseService adminCourseService) {
        this.adminCourseService = adminCourseService;
    }

    @GetMapping
    public Result<List<AdminCourseResponse>> list() {
        return Result.success(adminCourseService.listCourses());
    }

    @PostMapping
    public Result<AdminCourseResponse> create(@Valid @RequestBody AdminCourseRequest request) {
        return Result.success(adminCourseService.createCourse(request), "课程已创建");
    }

    @PostMapping("/media")
    public Result<CourseMediaUploadResponse> upload(
            @RequestParam("file") MultipartFile file) {
        return Result.success(adminCourseService.uploadMedia(file), "视频上传成功");
    }

    @GetMapping("/{id}")
    public Result<AdminCourseResponse> detail(@PathVariable Long id) {
        return Result.success(adminCourseService.getCourse(id));
    }

    @PutMapping("/{id}")
    public Result<AdminCourseResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody AdminCourseRequest request) {
        return Result.success(adminCourseService.updateCourse(id, request), "课程已更新");
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        adminCourseService.deleteCourse(id);
        return Result.success(null, "课程已删除");
    }

    @PostMapping("/{courseId}/sessions")
    public Result<AdminCourseSessionResponse> createSession(
            @PathVariable Long courseId,
            @Valid @RequestBody AdminCourseSessionRequest request) {
        return Result.success(adminCourseService.createSession(courseId, request), "场次已创建");
    }

    @PutMapping("/sessions/{sessionId}")
    public Result<AdminCourseSessionResponse> updateSession(
            @PathVariable Long sessionId,
            @Valid @RequestBody AdminCourseSessionRequest request) {
        return Result.success(adminCourseService.updateSession(sessionId, request), "场次已更新");
    }

    @DeleteMapping("/sessions/{sessionId}")
    public Result<Void> deleteSession(@PathVariable Long sessionId) {
        adminCourseService.deleteSession(sessionId);
        return Result.success(null, "场次已删除");
    }

    @PostMapping("/{courseId}/lessons")
    public Result<AdminCourseLessonResponse> createLesson(
            @PathVariable Long courseId,
            @Valid @RequestBody AdminCourseLessonRequest request) {
        return Result.success(adminCourseService.createLesson(courseId, request), "课时已创建");
    }

    @PutMapping("/lessons/{lessonId}")
    public Result<AdminCourseLessonResponse> updateLesson(
            @PathVariable Long lessonId,
            @Valid @RequestBody AdminCourseLessonRequest request) {
        return Result.success(adminCourseService.updateLesson(lessonId, request), "课时已更新");
    }

    @DeleteMapping("/lessons/{lessonId}")
    public Result<Void> deleteLesson(@PathVariable Long lessonId) {
        adminCourseService.deleteLesson(lessonId);
        return Result.success(null, "课时已删除");
    }
}
