package com.opc.server;

import com.opc.server.entity.User;
import com.opc.server.repository.UserRepository;
import com.opc.server.security.TokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:course-integration-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "opc.seed.enabled=false",
        "opc.security.dev-token-enabled=false",
        "opc.mcp.deepwiki-enabled=false",
        "opc.storage.upload-dir=target/test-course-uploads"
})
@AutoConfigureMockMvc
class CourseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired TokenService tokenService;

    @Test
    void onlineVideoUnlocksAfterEnrollmentAndProgressIsSaved() throws Exception {
        User admin = saveUser("ADMIN");
        User learner = saveUser("USER");
        String adminToken = tokenService.issue(admin.getId(), admin.getUsername());
        String userToken = tokenService.issue(learner.getId(), learner.getUsername());

        long courseId = createCourse(adminToken, "ONLINE", "商品主图实战", 80);
        long lessonId = createLesson(adminToken, courseId, "https://video.example.com/lesson.mp4", 100);

        mockMvc.perform(get("/api/courses/" + courseId)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lessons[0].locked").value(true))
                .andExpect(jsonPath("$.data.lessons[0].videoUrl").value(nullValue()));

        String enrolled = mockMvc.perform(post("/api/courses/" + courseId + "/enrollments")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enrollmentNo", startsWith("ENR-")))
                .andReturn().getResponse().getContentAsString();
        long enrollmentId = objectMapper.readTree(enrolled).path("data").path("id").asLong();

        mockMvc.perform(get("/api/courses/" + courseId)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enrollment.id").value(enrollmentId))
                .andExpect(jsonPath("$.data.lessons[0].locked").value(false))
                .andExpect(jsonPath("$.data.lessons[0].videoUrl").value("https://video.example.com/lesson.mp4"));

        mockMvc.perform(put("/api/courses/lessons/" + lessonId + "/progress")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"progressSeconds\":95,\"completed\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.completed").value(true))
                .andExpect(jsonPath("$.data.courseProgressPercent").value(95));

        mockMvc.perform(get("/api/courses/enrollments/" + enrollmentId)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkedIn").value(false))
                .andExpect(jsonPath("$.data.progressPercent").value(95));
    }

    @Test
    void offlineCapacityCheckInAndAssessmentRulesAreEnforced() throws Exception {
        User admin = saveUser("ADMIN");
        User user1 = saveUser("USER");
        User user2 = saveUser("USER");
        String adminToken = tokenService.issue(admin.getId(), admin.getUsername());
        String user1Token = tokenService.issue(user1.getId(), user1.getUsername());
        String user2Token = tokenService.issue(user2.getId(), user2.getUsername());

        long courseId = createCourse(adminToken, "OFFLINE", "AI 电商训练营", 80);
        LocalDateTime now = LocalDateTime.now();
        Map<String, Object> session = new LinkedHashMap<>();
        session.put("city", "广州");
        session.put("term", "第 12 期");
        session.put("startAt", now.plusDays(1).toString());
        session.put("endAt", now.plusDays(2).toString());
        session.put("address", "广州市天河区培训教室");
        session.put("teacherName", "陈老师");
        session.put("capacity", 1);
        session.put("checkinStartAt", now.minusHours(1).toString());
        session.put("checkinEndAt", now.plusHours(1).toString());
        session.put("status", "OPEN");
        session.put("sortOrder", 1);
        String sessionJson = mockMvc.perform(post("/api/admin/courses/" + courseId + "/sessions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(session)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long sessionId = objectMapper.readTree(sessionJson).path("data").path("id").asLong();

        String enrolledJson = mockMvc.perform(post("/api/courses/" + courseId + "/enrollments")
                        .header("Authorization", "Bearer " + user1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":" + sessionId + "}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode enrolled = objectMapper.readTree(enrolledJson).path("data");
        long enrollmentId = enrolled.path("id").asLong();
        String credentialCode = enrolled.path("enrollmentNo").asText();

        mockMvc.perform(post("/api/courses/" + courseId + "/enrollments")
                        .header("Authorization", "Bearer " + user2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":" + sessionId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(put("/api/admin/course-enrollments/" + enrollmentId + "/assessment")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":88,\"comment\":\"表现不错\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/api/admin/course-enrollments/check-in")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"credentialCode\":\"" + credentialCode + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkedIn").value(true));

        mockMvc.perform(put("/api/admin/course-enrollments/" + enrollmentId + "/assessment")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":88,\"comment\":\"表现不错\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.score").value(88))
                .andExpect(jsonPath("$.data.passed").value(true));

        mockMvc.perform(get("/api/courses/enrollments/" + enrollmentId)
                        .header("Authorization", "Bearer " + user1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkedIn").value(true))
                .andExpect(jsonPath("$.data.score").value(88))
                .andExpect(jsonPath("$.data.passed").value(true));

        mockMvc.perform(get("/api/admin/courses")
                        .header("Authorization", "Bearer " + user1Token))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanUploadMp4AndInvalidMediaIsRejected() throws Exception {
        User admin = saveUser("ADMIN");
        String adminToken = tokenService.issue(admin.getId(), admin.getUsername());
        MockMultipartFile video = new MockMultipartFile(
                "file", "lesson.mp4", "video/mp4", new byte[]{1, 2, 3, 4});
        mockMvc.perform(multipart("/api/admin/courses/media")
                        .file(video)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url", startsWith("/upload/course_")));

        MockMultipartFile text = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "hello".getBytes());
        mockMvc.perform(multipart("/api/admin/courses/media")
                        .file(text)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
    }

    private User saveUser(String role) {
        String name = role.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(User.builder()
                .username(name).password("x").nickname(name)
                .role(role).credits(100).status(1).deleted(false).build());
    }

    private long createCourse(String adminToken, String type, String title, int passScore) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("subtitle", "真实课程副标题");
        payload.put("description", "真实课程简介");
        payload.put("courseType", type);
        payload.put("teacherName", "测试讲师");
        payload.put("teacherTitle", "高级讲师");
        payload.put("highlights", List.of("真实视频", "课程考核"));
        payload.put("passScore", passScore);
        payload.put("status", "PUBLISHED");
        payload.put("sortOrder", 1);
        String body = mockMvc.perform(post("/api/admin/courses")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).path("data").path("id").asLong();
    }

    private long createLesson(String adminToken, long courseId, String videoUrl, int durationSeconds) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("chapterTitle", "第一章");
        payload.put("title", "第一课");
        payload.put("summary", "课程视频测试");
        payload.put("teacherName", "测试讲师");
        payload.put("durationSeconds", durationSeconds);
        payload.put("videoSource", "URL");
        payload.put("videoUrl", videoUrl);
        payload.put("previewAllowed", false);
        payload.put("sortOrder", 1);
        String body = mockMvc.perform(post("/api/admin/courses/" + courseId + "/lessons")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).path("data").path("id").asLong();
    }
}
