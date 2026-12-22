package com.opc.server.entity.enums;

/** 课时视频来源。 */
public enum CourseVideoSource {
    UPLOAD("上传视频"),
    URL("外部链接");

    private final String label;

    CourseVideoSource(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
