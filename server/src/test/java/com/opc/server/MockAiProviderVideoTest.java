package com.opc.server;

import com.opc.server.ai.AiTaskRequest;
import com.opc.server.ai.impl.MockAiProvider;
import com.opc.server.config.StorageProperties;
import com.opc.server.entity.enums.TaskType;
import com.opc.server.storage.FileStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MockAiProviderVideoTest {

    @TempDir
    Path tempDir;

    @Test
    void generatesPlayableVideoFromReferenceImage() throws Exception {
        StorageProperties properties = new StorageProperties();
        properties.setUploadDir(tempDir.toString());
        properties.setPublicPath("/upload");
        FileStorageService storage = new FileStorageService(properties);
        BufferedImage reference = new BufferedImage(320, 480, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = reference.createGraphics();
        try {
            graphics.setColor(new Color(230, 190, 170));
            graphics.fillRect(0, 0, 320, 480);
            graphics.setColor(new Color(120, 150, 110));
            graphics.fillOval(60, 120, 200, 260);
        } finally {
            graphics.dispose();
        }
        Path source = tempDir.resolve("reference.png");
        ImageIO.write(reference, "png", source.toFile());

        MockAiProvider provider = new MockAiProvider(storage);
        AiTaskRequest request = new AiTaskRequest(
                "video-test-001",
                TaskType.IMAGE_TO_VIDEO,
                "缓慢推近，裙摆轻微摆动",
                "flicker",
                "/upload/reference.png",
                "motion_v1",
                "mock-video",
                0,
                null,
                null,
                null,
                null,
                0,
                Map.of("durationSeconds", 1));

        var result = provider.submit(request, percent -> {
        });

        assertThat(result.success()).isTrue();
        assertThat(result.resultUrl()).startsWith("/upload/").endsWith(".mp4");
        assertThat(result.thumbnailUrl()).startsWith("/upload/").endsWith(".png");
        assertThat(result.resultJson())
                .contains("\"referenceAnimated\":true")
                .contains("\"width\":640")
                .contains("\"height\":640");
        String filename = result.resultUrl().substring("/upload/".length());
        assertThat(storage.read(filename).length).isGreaterThan(1000);
    }
}
