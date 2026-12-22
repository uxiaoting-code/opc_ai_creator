package com.opc.server.dto;

/** 创建课程报名请求；线上课程 sessionId 为空。 */
public record CourseEnrollmentCreateRequest(Long sessionId) {
}
