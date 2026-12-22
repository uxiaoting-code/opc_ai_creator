package com.opc.server.entity.enums;

/** 课程类型。 */
public enum CourseType {
    ONLINE("线上课程"),
    OFFLINE("线下培训");

    private final String label;

    CourseType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
