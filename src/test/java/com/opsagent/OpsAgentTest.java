package com.opsagent;

import com.opsagent.agent.ConfirmationQueue;
import com.opsagent.agent.OpsAgent;
import com.opsagent.llm.LlmDiagnoser;
import com.opsagent.tool.OpsTools;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class OpsAgentTest {

    @SuppressWarnings("unchecked")
    private OpsAgent newAgent(int maxSteps) {
        OpsTools tools = new OpsTools();
        LlmDiagnoser llm = new LlmDiagnoser(mock(ObjectProvider.class), tools, "");
        return new OpsAgent(tools, FaultMemoryTest.newMemory(), llm,
                new ConfirmationQueue(tools), maxSteps, 60);
    }

    @Test
    void fullChainWithConfirmationQueue() {
        OpsAgent agent = newAgent(8);
        OpsAgent.AlertResult r = agent.handleAlert("order-service", "接口超时 数据库连接池耗尽");
        assertTrue(r.rootCause().contains("连接池"));
        assertEquals("rule", r.engine()); // 无 LLM Key 时规则兜底
        var actions = r.trace().stream().map(t -> String.valueOf(t.get("action"))).toList();
        for (String tool : new String[]{"query_logs", "query_metrics", "inspect_database",
                "network_diagnose", "list_alerts", "scale_db_pool"}) {
            assertTrue(actions.contains(tool), tool);
        }
        assertEquals(1, r.pendingConfirmations().size());
        var item = r.pendingConfirmations().get(0);
        assertEquals("scale_db_pool", item.getTool());
        assertEquals("pending", item.getStatus());
    }

    @Test
    void approveAndReject() {
        OpsTools tools = new OpsTools();
        ConfirmationQueue queue = new ConfirmationQueue(tools);
        var a = queue.enqueue("scale_db_pool", "order-service", "连接池打满");
        assertEquals("approved", queue.approve(a.getId()).getStatus());
        assertTrue(a.getResult().contains("扩容"));
        var b = queue.enqueue("restart_service", "order-service", "CPU 高");
        assertEquals("rejected", queue.reject(b.getId()).getStatus());
        assertTrue(queue.pending().isEmpty());
    }

    @Test
    void maxStepsCircuitBreaker() {
        assertThrows(IllegalStateException.class,
                () -> newAgent(2).handleAlert("order-service", "接口超时"));
    }

    @Test
    void healthyServiceNoPlan() {
        OpsAgent.AlertResult r = newAgent(8).handleAlert("pay-service", "偶发抖动");
        assertTrue(r.pendingConfirmations().isEmpty());
    }
}
