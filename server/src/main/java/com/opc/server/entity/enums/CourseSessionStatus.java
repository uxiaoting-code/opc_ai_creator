package com.opc.server.entity.enums;

/** 线下课程场次状态。 */
public enum CourseSessionStatus {
    OPEN("可报名"),
    CLOSED("已关闭"),
    CANCELLED("已取消");

    private final String label;

    CourseSessionStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
