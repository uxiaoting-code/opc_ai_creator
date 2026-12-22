package com.opc.server.dto;

/** 课程播放进度响应。 */
public record CourseProgressResponse(
        Long lessonId,
        int progressSeconds,
        boolean completed,
        int courseProgressPercent
) {
}
