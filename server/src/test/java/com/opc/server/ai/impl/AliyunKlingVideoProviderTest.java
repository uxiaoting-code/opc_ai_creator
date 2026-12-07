package com.opc.server.ai.impl;

import com.opc.server.ai.AiTaskRequest;
import com.opc.server.config.AliyunKlingVideoProperties;
import com.opc.server.config.StorageProperties;
import com.opc.server.entity.enums.TaskType;
import com.opc.server.storage.FileStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AliyunKlingVideoProviderTest {

    @Test
    void localUploadedImageIsConvertedToDataUri(@TempDir Path tempDir) throws Exception {
        StorageProperties storageProperties = new StorageProperties();
        storageProperties.setUploadDir(tempDir.toString());
        FileStorageService storage = new FileStorageService(storageProperties);
        String localUrl = storage.saveBytes("hello".getBytes(), "png", "reference");
        ObjectMapper objectMapper = new ObjectMapper();
        AliyunKlingVideoProvider provider = new AliyunKlingVideoProvider(
                new AliyunKlingVideoProperties(), objectMapper, storage);
        AiTaskRequest request = new AiTaskRequest(
                "task-local-reference", TaskType.IMAGE_TO_VIDEO,
                "轻微移动", null, localUrl, null, "test-model",
                20, 6.0, 1024, 576, null, 0, Map.of());

        Map<String, Object> body = provider.buildSubmitBody(request);

        assertThat(objectMapper.writeValueAsString(body))
                .contains("data:image/png;base64,aGVsbG8=");
    }
}
