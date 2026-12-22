package com.opc.server.dto;

/** 课程视频上传结果。 */
public record CourseMediaUploadResponse(
        String url,
        String mediaType,
        long size
) {
}
