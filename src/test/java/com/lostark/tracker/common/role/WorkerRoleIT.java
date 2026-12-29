package com.lostark.tracker.common.role;

import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * worker 역할로 실제 기동한다: 컨트롤러 없이 컨텍스트가 뜨고, compose가 보는 헬스체크에 답하며, 수집과 소식 예약
 * 작업이 등록된다. 하루 한 번 백필은 {@code test} 프로필에서 빠지므로 여기서는 두 개다.
 */
@SpringBootTest(properties = "app.role=worker")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkerRoleIT extends PostgresRedisContainers {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ScheduledAnnotationBeanPostProcessor scheduling;

    @Test
    void schedulesCollectionAndAnswersOnlyTheHealthCheck() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mockMvc.perform(get("/api/items")).andExpect(status().isNotFound());

        assertThat(scheduling.getScheduledTasks()).hasSize(2);
    }
}
