package com.opsagent.tool;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 6 类运维工具（日志/监控/告警/部署/数据库巡检/网络诊断），读/写分级。
 *
 * <p>同一套工具三个入口共用：Spring AI {@code @Tool} 供 ChatClient 工具调用、
 * MCP Server 暴露给外部客户端、Agent 处置链内部调用。
 * 写工具（重启、扩容连接池）被模型/MCP 直接调用时只返回“需人工确认”，
 * 真正执行只能经确认队列批准后走 {@link #executeWrite}。</p>
 *
 * <p>后端为可替换的模拟数据源（演示环境无真实 ES/Prometheus/K8s），
 * 接入真实系统时替换各方法实现即可，权限逻辑不变。</p>
 */
@Component
public class OpsTools {

    public enum Risk { READ, WRITE }

    public record ToolMeta(String name, String category, String description, Risk risk) {}

    public static final List<ToolMeta> REGISTRY = List.of(
            new ToolMeta("query_logs", "日志", "查询服务日志（Elasticsearch）", Risk.READ),
            new ToolMeta("query_metrics", "监控", "查询监控指标 CPU/内存/连接数/P99/错误率（Prometheus）", Risk.READ),
            new ToolMeta("list_alerts", "告警", "查询当前告警列表（Alertmanager）", Risk.READ),
            new ToolMeta("restart_service", "部署", "重启服务（Kubernetes rollout restart）", Risk.WRITE),
            new ToolMeta("inspect_database", "数据库巡检", "巡检数据库连接、慢查询与锁等待", Risk.READ),
            new ToolMeta("scale_db_pool", "数据库巡检", "扩容数据库连接池上限", Risk.WRITE),
            new ToolMeta("network_diagnose", "网络诊断", "DNS/TCP 连通性与丢包诊断", Risk.READ));

    public static ToolMeta meta(String name) {
        return REGISTRY.stream().filter(t -> t.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知工具：" + name));
    }

    public static class ConfirmationRequiredException extends RuntimeException {
        public ConfirmationRequiredException(String tool) {
            super("高风险操作 " + tool + " 需人工确认，未自动执行");
        }
    }

    // ---------------- 模拟后端数据 ----------------
    private static final Map<String, List<String>> LOGS = Map.of(
            "order-service", List.of("ERROR DB connection pool exhausted",
                    "WARN slow query 2.3s", "ERROR request timeout after 5000ms"),
            "pay-service", List.of("INFO health ok", "INFO payment callback processed"));
    private static final Map<String, Map<String, Object>> METRICS = Map.of(
            "order-service", Map.of("cpu", 0.92, "mem", 0.88, "dbActiveConn", 200,
                    "dbMaxConn", 200, "p99Ms", 4800, "errorRate", 0.12),
            "pay-service", Map.of("cpu", 0.35, "mem", 0.50, "dbActiveConn", 40,
                    "dbMaxConn", 200, "p99Ms", 180, "errorRate", 0.001));
    private static final Map<String, Map<String, Object>> DB = Map.of(
            "order-service", Map.of("activeConn", 200, "maxConn", 200,
                    "slowQueries", 17, "longestQueryS", 2.3, "lockWaits", 5),
            "pay-service", Map.of("activeConn", 40, "maxConn", 200,
                    "slowQueries", 0, "longestQueryS", 0.1, "lockWaits", 0));
    private static final Map<String, Map<String, Object>> NETWORK = Map.of(
            "order-service", Map.of("dnsOk", true, "tcpConnectMs", 12,
                    "packetLoss", 0.0, "upstream", "db-primary:3306 reachable"),
            "pay-service", Map.of("dnsOk", true, "tcpConnectMs", 8,
                    "packetLoss", 0.0, "upstream", "db-primary:3306 reachable"));

    // ---------------- Spring AI @Tool 入口（模型可调用） ----------------
    @Tool(name = "query_logs", description = "查询服务日志")
    public List<String> queryLogs(@ToolParam(description = "服务名") String service) {
        return LOGS.getOrDefault(service, List.of("无日志"));
    }

    @Tool(name = "query_metrics", description = "查询监控指标：CPU/内存/数据库连接数/P99/错误率")
    public Map<String, Object> queryMetrics(@ToolParam(description = "服务名") String service) {
        return METRICS.getOrDefault(service, Map.of());
    }

    @Tool(name = "list_alerts", description = "查询当前告警列表")
    public List<Map<String, Object>> listAlerts(@ToolParam(description = "服务名") String service) {
        List<Map<String, Object>> all = List.of(
                Map.of("id", "AL-1001", "service", "order-service", "level", "P1",
                        "title", "接口超时率升高", "status", "firing"),
                Map.of("id", "AL-1002", "service", "pay-service", "level", "P3",
                        "title", "CPU 使用率波动", "status", "resolved"));
        return all.stream().filter(a -> service == null || service.isBlank()
                || a.get("service").equals(service)).toList();
    }

    @Tool(name = "inspect_database", description = "巡检数据库连接、慢查询与锁等待")
    public Map<String, Object> inspectDatabase(@ToolParam(description = "服务名") String service) {
        return DB.getOrDefault(service, Map.of());
    }

    @Tool(name = "network_diagnose", description = "DNS/TCP 连通性与丢包诊断")
    public Map<String, Object> networkDiagnose(@ToolParam(description = "服务名") String service) {
        return NETWORK.getOrDefault(service, Map.of("dnsOk", true, "packetLoss", 0.0));
    }

    @Tool(name = "restart_service", description = "重启服务（写操作，需人工确认后执行）")
    public String restartService(@ToolParam(description = "服务名") String service) {
        return "高风险操作 restart_service 已提交人工确认，未自动执行";
    }

    @Tool(name = "scale_db_pool", description = "扩容数据库连接池（写操作，需人工确认后执行）")
    public String scaleDbPool(@ToolParam(description = "服务名") String service) {
        return "高风险操作 scale_db_pool 已提交人工确认，未自动执行";
    }

    // ---------------- 统一调用入口（Agent / MCP 共用，权限护栏） ----------------
    /** 未确认调用写工具直接抛 {@link ConfirmationRequiredException}。 */
    public Object call(String name, String service, boolean confirmed) {
        if (service == null || service.isBlank()) {
            throw new IllegalArgumentException("service 不能为空");
        }
        ToolMeta meta = meta(name);
        if (meta.risk() == Risk.WRITE) {
            if (!confirmed) throw new ConfirmationRequiredException(name);
            return executeWrite(name, service);
        }
        return switch (name) {
            case "query_logs" -> queryLogs(service);
            case "query_metrics" -> queryMetrics(service);
            case "list_alerts" -> listAlerts(service);
            case "inspect_database" -> inspectDatabase(service);
            case "network_diagnose" -> networkDiagnose(service);
            default -> throw new IllegalArgumentException("未知工具：" + name);
        };
    }

    /** 写操作真正执行处：只能由确认队列批准后调用。 */
    public String executeWrite(String name, String service) {
        return switch (name) {
            case "restart_service" -> service + " 已重启";
            case "scale_db_pool" -> service + " 连接池已扩容";
            default -> throw new IllegalArgumentException("非写工具：" + name);
        };
    }
}
