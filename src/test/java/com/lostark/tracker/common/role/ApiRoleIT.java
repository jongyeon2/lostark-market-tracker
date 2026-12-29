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

/** api 역할로 실제 기동한다: worker 전용 빈이 없어도 컨텍스트가 뜨고, 요청에 답하며, 예약 작업은 하나도 없다. */
@SpringBootTest(properties = "app.role=api")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiRoleIT extends PostgresRedisContainers {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ScheduledAnnotationBeanPostProcessor scheduling;

    @Test
    void servesRequestsWithoutScheduledTasks() throws Exception {
        mockMvc.perform(get("/api/items")).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/items")).andExpect(status().isUnauthorized());

        assertThat(scheduling.getScheduledTasks()).isEmpty();
    }
}
