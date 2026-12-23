package com.opsagent;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 全栈冒烟：Spring Boot + H2 + REST 告警接入、统一返回体、确认审批、参数校验。 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:ops;DB_CLOSE_DELAY=-1",
        "spring.ai.openai.api-key=not-configured"})
class OpsAgentApplicationTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void alertFlow() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("ok"));

        String body = mockMvc.perform(post("/api/alert")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"service\":\"order-service\","
                                + "\"symptom\":\"接口超时 数据库连接池耗尽\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.engine").value("rule"))
                .andReturn().getResponse().getContentAsString();
        assertTrue(body.contains("连接池"), body);
        Matcher m = Pattern.compile("\"pendingConfirmations\":\\[\\{\"id\":(\\d+)").matcher(body);
        assertTrue(m.find(), body);

        mockMvc.perform(post("/api/confirmations/" + m.group(1) + "/approve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("approved"));

        // 参数校验：空字段返回 400 + 业务错误码
        mockMvc.perform(post("/api/alert")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"service\":\"\",\"symptom\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }
}
