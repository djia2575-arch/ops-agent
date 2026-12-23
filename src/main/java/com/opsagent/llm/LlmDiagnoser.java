package com.opsagent.llm;

import com.opsagent.agent.Diagnosis;
import com.opsagent.memory.FaultMemory;
import com.opsagent.tool.OpsTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Spring AI ChatClient 根因推理（OpenAI 兼容模型，注册 @Tool 工具调用）。
 * 无 API Key 或调用失败返回 empty，Agent 自动降级规则引擎。
 */
@Component
public class LlmDiagnoser {

    private static final Logger LOGGER = LoggerFactory.getLogger(LlmDiagnoser.class);

    private final ObjectProvider<ChatClient.Builder> chatClientBuilder;
    private final OpsTools tools;
    private final String apiKey;

    public LlmDiagnoser(ObjectProvider<ChatClient.Builder> chatClientBuilder,
                        OpsTools tools,
                        @Value("${spring.ai.openai.api-key:}") String apiKey) {
        this.chatClientBuilder = chatClientBuilder;
        this.tools = tools;
        this.apiKey = apiKey;
    }

    public boolean available() {
        return apiKey != null && !apiKey.isBlank() && !"not-configured".equals(apiKey);
    }

    public Optional<Diagnosis> diagnose(String service, String symptom,
                                        Map<String, Object> evidence,
                                        List<FaultMemory.Fault> memoryHits) {
        if (!available() || chatClientBuilder.getIfAvailable() == null) {
            return Optional.empty();
        }
        try {
            String prompt = "你是资深 SRE。根据告警与证据定位根因，只输出 JSON："
                    + "{\"root_cause\":\"...\",\"plan\":[{\"tool\":\"工具名\",\"service\":\"服务名\"}]}"
                    + "可用写工具：restart_service、scale_db_pool；无把握时 plan 为空。\n"
                    + "服务：" + service + "\n告警：" + symptom
                    + "\n证据：" + evidence + "\n历史相似故障：" + memoryHits;
            String text = chatClientBuilder.getObject().build()
                    .prompt().user(prompt)
                    .tools(tools)   // Spring AI 工具调用：模型可自行查日志/指标
                    .call().content();
            return parse(text, service);
        } catch (Exception e) {
            LOGGER.warn("LLM 推理失败，降级规则引擎：{}", e.getMessage());
            return Optional.empty();
        }
    }

    static Optional<Diagnosis> parse(String text, String service) {
        if (text == null) return Optional.empty();
        Matcher root = Pattern.compile("\"root_cause\"\\s*:\\s*\"([^\"]+)\"").matcher(text);
        if (!root.find()) return Optional.empty();
        List<Diagnosis.PlanStep> plan = new java.util.ArrayList<>();
        Matcher tools = Pattern.compile("\"tool\"\\s*:\\s*\"(restart_service|scale_db_pool)\"")
                .matcher(text);
        java.util.Set<String> seen = new java.util.HashSet<>();
        while (tools.find()) {
            if (seen.add(tools.group(1))) {
                plan.add(new Diagnosis.PlanStep(tools.group(1), service));
            }
        }
        return Optional.of(new Diagnosis(root.group(1), plan));
    }
}
