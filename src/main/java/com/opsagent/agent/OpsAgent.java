package com.opsagent.agent;

import com.opsagent.llm.LlmDiagnoser;
import com.opsagent.memory.FaultMemory;
import com.opsagent.tool.OpsTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ReAct Agent：思考—行动—观察循环。
 * 记忆召回 → 多工具取证 → 根因推理（LLM / 规则兜底）→ 处置计划（写操作入确认队列）。
 * 最大步数与超时双熔断，全程 Trace 可回放。
 */
@Component
public class OpsAgent {

    private static final Logger LOGGER = LoggerFactory.getLogger(OpsAgent.class);

    public record AlertResult(String service, String symptom, String rootCause,
                              String engine, int steps,
                              List<ConfirmationQueue.Item> pendingConfirmations,
                              List<Map<String, Object>> trace) {}

    private final OpsTools tools;
    private final FaultMemory memory;
    private final LlmDiagnoser llm;
    private final ConfirmationQueue queue;
    private final int maxSteps;
    private final long timeoutSeconds;

    public OpsAgent(OpsTools tools, FaultMemory memory, LlmDiagnoser llm,
                    ConfirmationQueue queue,
                    @Value("${ops.agent.max-steps:8}") int maxSteps,
                    @Value("${ops.agent.timeout-seconds:60}") long timeoutSeconds) {
        this.tools = tools;
        this.memory = memory;
        this.llm = llm;
        this.queue = queue;
        this.maxSteps = maxSteps;
        this.timeoutSeconds = timeoutSeconds;
    }

    public AlertResult handleAlert(String service, String symptom) {
        if (service == null || service.isBlank()
                || symptom == null || symptom.isBlank()) {
            throw new IllegalArgumentException("service 与 symptom 不能为空");
        }
        long started = System.currentTimeMillis();
        List<Map<String, Object>> trace = new ArrayList<>();
        int steps = 0;

        List<FaultMemory.Fault> hits = memory.recall(symptom, 3);
        trace.add(Map.of("thought", "收到告警 " + service + ": " + symptom,
                "memoryHits", hits));

        Map<String, Object> evidence = new LinkedHashMap<>();
        for (String tool : List.of("query_logs", "query_metrics", "inspect_database",
                "network_diagnose", "list_alerts")) {
            checkBudget(++steps, started);
            Object obs = tools.call(tool, service, false);
            evidence.put(tool, obs);
            trace.add(Map.of("action", tool, "service", service, "observation", obs));
        }

        checkBudget(steps, started);
        var llmResult = llm.diagnose(service, symptom, evidence, hits);
        checkBudget(steps, started);
        String engine = llmResult.isPresent() ? "llm" : "rule";
        Diagnosis diagnosis = llmResult.orElseGet(() -> ruleDiagnose(service, evidence));
        trace.add(Map.of("thought", "根因定位（" + engine + "）：" + diagnosis.rootCause(),
                "plan", diagnosis.plan()));

        List<ConfirmationQueue.Item> created = new ArrayList<>();
        for (Diagnosis.PlanStep step : diagnosis.plan()) {
            checkBudget(++steps, started);
            Object obs;
            try {
                obs = tools.call(step.tool(), step.service(), false);
            } catch (OpsTools.ConfirmationRequiredException e) {
                ConfirmationQueue.Item item =
                        queue.enqueue(step.tool(), step.service(), diagnosis.rootCause());
                created.add(item);
                obs = "高风险操作 " + step.tool() + " 已提交人工确认（确认队列 #"
                        + item.getId() + "），未自动执行";
            }
            trace.add(Map.of("action", step.tool(), "service", step.service(),
                    "observation", obs));
        }

        LOGGER.info("告警处置完成：service={}, engine={}, steps={}, rootCause={}",
                service, engine, steps, diagnosis.rootCause());
        memory.add(symptom, diagnosis.rootCause(), "处置计划见 Trace，写操作经人工确认后执行");
        return new AlertResult(service, symptom, diagnosis.rootCause(), engine, steps,
                created, trace);
    }

    private void checkBudget(int steps, long started) {
        if (steps > maxSteps) throw new IllegalStateException("超过最大步数熔断");
        if (System.currentTimeMillis() - started > timeoutSeconds * 1000) {
            throw new IllegalStateException("处置超时熔断");
        }
    }

    /** 规则推理兜底：连接池打满 / CPU 打满 / 网络异常 / 未知。 */
    @SuppressWarnings("unchecked")
    static Diagnosis ruleDiagnose(String service, Map<String, Object> evidence) {
        Map<String, Object> metrics =
                (Map<String, Object>) evidence.getOrDefault("query_metrics", Map.of());
        Map<String, Object> db =
                (Map<String, Object>) evidence.getOrDefault("inspect_database", Map.of());
        Map<String, Object> net =
                (Map<String, Object>) evidence.getOrDefault("network_diagnose", Map.of());
        int active = ((Number) db.getOrDefault("activeConn",
                metrics.getOrDefault("dbActiveConn", 0))).intValue();
        int max = ((Number) db.getOrDefault("maxConn",
                metrics.getOrDefault("dbMaxConn", 0))).intValue();
        if (max > 0 && active >= max) {
            return new Diagnosis("数据库连接池打满，慢查询占用连接导致接口超时",
                    List.of(new Diagnosis.PlanStep("scale_db_pool", service)));
        }
        if (((Number) metrics.getOrDefault("cpu", 0)).doubleValue() >= 0.9) {
            return new Diagnosis("CPU 使用率过高，服务处理能力打满",
                    List.of(new Diagnosis.PlanStep("restart_service", service)));
        }
        if (((Number) net.getOrDefault("packetLoss", 0)).doubleValue() > 0.05
                || Boolean.FALSE.equals(net.get("dnsOk"))) {
            return new Diagnosis("网络连通性异常（丢包/DNS），建议人工排查网络链路", List.of());
        }
        return new Diagnosis("未发现资源瓶颈，建议人工排查", List.of());
    }
}
