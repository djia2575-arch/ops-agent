package com.opsagent;

import com.opsagent.mcp.McpToolsServer;
import com.opsagent.tool.OpsTools;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class McpToolsServerTest {

    private final McpToolsServer server = new McpToolsServer(new OpsTools());

    private McpSchema.CallToolResult call(String name, Map<String, Object> args) {
        var spec = server.toolSpecifications().stream()
                .filter(s -> s.tool().name().equals(name)).findFirst().orElseThrow();
        return spec.callHandler().apply(null, new McpSchema.CallToolRequest(name, args));
    }

    @Test
    void exposesAllTools() {
        Set<String> names = server.toolSpecifications().stream()
                .map(s -> s.tool().name()).collect(Collectors.toSet());
        assertTrue(names.containsAll(Set.of("query_logs", "query_metrics", "list_alerts",
                "restart_service", "inspect_database", "network_diagnose")));
    }

    @Test
    void readToolCall() {
        var result = call("query_metrics", Map.of("service", "order-service"));
        assertEquals(Boolean.FALSE, result.isError());
        assertTrue(result.content().toString().contains("cpu"));
    }

    @Test
    void writeToolBlockedThenConfirmed() {
        var blocked = call("restart_service", Map.of("service", "order-service"));
        assertEquals(Boolean.TRUE, blocked.isError());
        assertTrue(blocked.content().toString().contains("人工确认"));
        var ok = call("restart_service",
                Map.of("service", "order-service", "confirmed", true));
        assertEquals(Boolean.FALSE, ok.isError());
    }
}
