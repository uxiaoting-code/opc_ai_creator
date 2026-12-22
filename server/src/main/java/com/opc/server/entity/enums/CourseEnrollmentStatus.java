package com.opc.server.entity.enums;

/** 课程报名状态。 */
public enum CourseEnrollmentStatus {
    ENROLLED("已报名"),
    CANCELLED("已取消");

    private final String label;

    CourseEnrollmentStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
