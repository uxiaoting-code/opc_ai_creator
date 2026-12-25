package com.opc.server;

import com.opc.server.entity.AiTask;
import com.opc.server.entity.Work;
import com.opc.server.entity.enums.TaskStatus;
import com.opc.server.entity.enums.TaskType;
import com.opc.server.entity.enums.WorkType;
import com.opc.server.repository.AiTaskRepository;
import com.opc.server.repository.SkillRepository;
import com.opc.server.repository.WorkRepository;
import com.opc.server.service.WorkService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 回归测试：作品未绑定 Skill 时，列表接口仍应正常返回。
 */
@DataJpaTest
class WorkServiceDataTest {

    @Autowired
    private WorkRepository workRepository;

    @Autowired
    private SkillRepository skillRepository;

    @Autowired
    private AiTaskRepository taskRepository;

    @Test
    void listsWorkWhenSkillIdIsNull() {
        workRepository.save(Work.builder()
                .userId(1L)
                .taskId(1L)
                .title("未绑定线路的作品")
                .type(WorkType.IMAGE)
                .resourceUrl("/upload/test.png")
                .prompt("test prompt")
                .skillId(null)
                .isPublic(false)
                .likeCount(0)
                .viewCount(0)
                .deleted(false)
                .build());

        WorkService service = new WorkService(workRepository, skillRepository, taskRepository);
        var responses = service.listMyWorks(1L, 1, 20, null);

        assertThat(responses).hasSize(1);
        assertThat(responses.getFirst().skillName()).isNull();
    }

    @Test
    void persistsThirdPartyResultUrlLongerThanLegacy255Characters() {
        String longUrl = "https://ark-content-generation.example.com/"
                + "image/".repeat(100)
                + "generated.png";

        Work saved = workRepository.saveAndFlush(Work.builder()
                .userId(1L)
                .taskId(2L)
                .title("长 URL 作品")
                .type(WorkType.IMAGE)
                .resourceUrl(longUrl)
                .prompt("test prompt")
                .isPublic(false)
                .likeCount(0)
                .viewCount(0)
                .deleted(false)
                .build());

        assertThat(saved.getResourceUrl())
                .hasSizeGreaterThan(255)
                .isEqualTo(longUrl);
    }

    @Test
    void videoWorkUsesReferenceFrameWhenProviderReturnsNoCover() {
        AiTask task = taskRepository.save(AiTask.builder()
                .taskNo("task-video-cover")
                .userId(1L)
                .type(TaskType.IMAGE_TO_VIDEO)
                .status(TaskStatus.SUCCESS)
                .refImageUrl("/upload/reference-frame.png")
                .resultUrl("/upload/generated-video.mp4")
                .deleted(false)
                .build());
        workRepository.save(Work.builder()
                .userId(1L)
                .taskId(task.getId())
                .title("视频作品")
                .type(WorkType.VIDEO)
                .coverUrl(null)
                .resourceUrl(task.getResultUrl())
                .isPublic(false)
                .likeCount(0)
                .viewCount(0)
                .deleted(false)
                .build());

        WorkService service = new WorkService(workRepository, skillRepository, taskRepository);
        var responses = service.listMyWorks(1L, 1, 20, null);

        assertThat(responses).hasSize(1);
        assertThat(responses.getFirst().coverUrl()).isEqualTo("/upload/reference-frame.png");
    }
}
