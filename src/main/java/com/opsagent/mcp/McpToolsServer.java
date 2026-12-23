package com.opsagent.mcp;

import com.opsagent.tool.OpsTools;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

/**
 * MCP Server（MCP Java SDK 2.2.1，stdio + JSON-RPC）：
 * 把同一套运维工具暴露给 Claude Code / Cursor 等 MCP 客户端。
 * 以 mcp profile 启动：java -jar ops-agent.jar --spring.profiles.active=mcp
 * 写工具未带 confirmed=true 时返回 isError，提示需人工确认。
 */
@Component
@Profile("mcp")
public class McpToolsServer {

    private final OpsTools tools;
    private final JsonMapper objectMapper = JsonMapper.builder().build();
    private McpSyncServer server;

    public McpToolsServer(OpsTools tools) {
        this.tools = tools;
    }

    /** 工具规格列表（与传输层解耦，便于单测直接调用 handler）。 */
    public List<McpServerFeatures.SyncToolSpecification> toolSpecifications() {
        Map<String, Object> schema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "service", Map.of("type", "string", "description", "服务名"),
                        "confirmed", Map.of("type", "boolean",
                                "description", "写操作人工确认标记")),
                "required", List.of("service"));
        return OpsTools.REGISTRY.stream().map(meta -> {
            McpSchema.Tool tool = McpSchema.Tool.builder(meta.name(), schema)
                    .description(meta.description()).build();
            return McpServerFeatures.SyncToolSpecification.builder()
                    .tool(tool)
                    .callHandler((exchange, request) -> {
                Map<String, Object> args = request.arguments() == null
                        ? Map.of() : request.arguments();
                String service = String.valueOf(args.getOrDefault("service", ""));
                boolean confirmed = Boolean.TRUE.equals(args.get("confirmed"));
                try {
                    Object obs = tools.call(meta.name(), service, confirmed);
                    return McpSchema.CallToolResult.builder()
                            .addTextContent(objectMapper.writeValueAsString(obs))
                            .isError(false).build();
                } catch (OpsTools.ConfirmationRequiredException e) {
                    return McpSchema.CallToolResult.builder()
                            .addTextContent(e.getMessage()).isError(true).build();
                } catch (Exception e) {
                    return McpSchema.CallToolResult.builder()
                            .addTextContent("工具执行失败：" + e.getMessage())
                            .isError(true).build();
                }
                    }).build();
        }).toList();
    }

    @PostConstruct
    public void start() {
        var transport = new StdioServerTransportProvider(McpJsonDefaults.getMapper());
        this.server = McpServer.sync(transport)
                .serverInfo("ops-agent", "1.0.0")
                .capabilities(McpSchema.ServerCapabilities.builder().tools(true).build())
                .tools(toolSpecifications())
                .build();
    }

    /** 容器关闭时释放 stdio 传输与工具注册。 */
    @PreDestroy
    public void close() {
        if (server != null) {
            server.close();
        }
    }
}
