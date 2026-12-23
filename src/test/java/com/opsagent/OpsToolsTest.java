package com.opsagent;

import com.opsagent.tool.OpsTools;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class OpsToolsTest {
    private final OpsTools tools = new OpsTools();

    @Test
    void sixCategories() {
        Set<String> cats = OpsTools.REGISTRY.stream()
                .map(OpsTools.ToolMeta::category).collect(Collectors.toSet());
        assertEquals(Set.of("日志", "监控", "告警", "部署", "数据库巡检", "网络诊断"), cats);
    }

    @Test
    void readToolsExecute() {
        assertFalse(tools.queryLogs("order-service").isEmpty());
        assertEquals(200, tools.queryMetrics("order-service").get("dbMaxConn"));
        assertFalse(tools.listAlerts("order-service").isEmpty());
        assertEquals(200, tools.inspectDatabase("order-service").get("maxConn"));
        assertEquals(true, tools.networkDiagnose("order-service").get("dnsOk"));
    }

    @Test
    void writeToolsRequireConfirmation() {
        assertThrows(OpsTools.ConfirmationRequiredException.class,
                () -> tools.call("restart_service", "order-service", false));
        assertThrows(OpsTools.ConfirmationRequiredException.class,
                () -> tools.call("scale_db_pool", "order-service", false));
        assertTrue(tools.call("restart_service", "order-service", true)
                .toString().contains("已重启"));
        // @Tool 入口被模型直接调用也只返回待确认，不执行
        assertTrue(tools.restartService("order-service").contains("人工确认"));
    }

    @Test
    void unknownTool() {
        assertThrows(IllegalArgumentException.class,
                () -> tools.call("no_such_tool", "x", true));
    }
}
