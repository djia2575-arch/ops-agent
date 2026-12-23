# 智能运维助手 ops-agent

**告警进来，Agent 自主查日志、看指标、巡检数据库、诊断网络，定位根因并给出处置计划——高风险写操作绝不自动执行，先进人工确认队列，批准后才动手。**

![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.1-black)
![Spring AI](https://img.shields.io/badge/Spring%20AI-2.1.1-black)
![MCP](https://img.shields.io/badge/MCP%20Java%20SDK-2.2.1-black)
![Java](https://img.shields.io/badge/Java-17%2B-black)
![Tests](https://img.shields.io/badge/tests-18%20passed-black)

> **一分钟体验（无需 API Key）**：`mvn spring-boot:run` → 打开 http://localhost:8000 → 点「发送告警」，看完整处置 Trace 与待确认队列。无 Key 时自动降级规则推理，处置链照常跑通；填 `LLM_API_KEY` 后根因推理走大模型（OpenAI 兼容）。

![架构图](docs/architecture.svg)

## 亮点

- **ReAct Agent + 双熔断**：记忆召回 → 五类只读工具取证 → 根因推理 → 处置计划，全程 Trace 可回放；最大步数与超时双熔断防死循环。
- **权限护栏三入口统一**：6 类工具读/写分级；重启、扩容等写操作无论从 Agent、Spring AI `@Tool` 还是 MCP 被调用，未经人工确认一律拦截（Human-in-the-loop）。
- **同一套工具，两种暴露**：Spring AI `@Tool` 供 ChatClient 工具调用；MCP Java SDK stdio Server 暴露给 Claude Code / Cursor 等任何 MCP 客户端，REST 与 MCP 共用同一业务层。
- **故障记忆**：历史故障按「现象—根因—处置」存入 H2，中文二元分词 Jaccard 相似检索，相似故障先匹配经验再推理；每次处置自动沉淀新记忆。
- **LLM 可插拔、永不掉链**：OpenAI 兼容模型结构化输出处置计划（写工具白名单校验+去重）；无 Key 或调用失败自动降级规则引擎。
- **小内存友好**：端口可配置、连接池与 Tomcat 线程收紧、Docker 默认 `-Xmx256m`，低配服务器可直接部署。

## 技术栈（2026-12 最新稳定版）

| 组件 | 版本 | 说明 |
|---|---|---|
| Java | 17（兼容 21/25） | 编译基线 |
| Spring Boot | 4.2.1 | Web / JDBC / Validation |
| Spring AI | 2.1.1 | ChatClient + `@Tool` 工具调用 |
| MCP Java SDK | 2.2.1 | stdio JSON-RPC MCP Server |
| H2 | Boot 管理版本 | 故障记忆库（文件持久化） |
| JUnit 5 | Boot 管理版本 | 18 个测试 |

## 快速启动

```bash
# 方式一：本地运行（JDK 17+，Maven 3.9+）
mvn spring-boot:run            # 打开 http://localhost:8000

# 方式二：Docker
docker compose up --build      # 打开 http://localhost:8000

# 跑测试
mvn test
```

发送一条告警：

```bash
curl -X POST localhost:8000/api/alert -H 'Content-Type: application/json' \
  -d '{"service":"order-service","symptom":"接口超时 数据库连接池耗尽"}'
# 批准队列中的写操作（id 见返回的 pendingConfirmations）
curl -X POST localhost:8000/api/confirmations/1/approve
```

配置见 `.env.example`：`PORT`（默认 8000）、`LLM_API_KEY/LLM_BASE_URL/LLM_MODEL`（可选）、`OPS_DB_PATH`、`OPS_MAX_STEPS`、`OPS_TIMEOUT_SECONDS`。

## MCP 接入

同一 jar 以 mcp profile 启动即为标准 MCP Server（stdio + JSON-RPC，日志走 stderr 不污染协议通道）：

```bash
mvn package -DskipTests
java -jar target/ops-agent-1.0.0.jar --spring.profiles.active=mcp
```

在支持 MCP 的客户端（如 Claude Code、Cursor）中配置：

```json
{
  "mcpServers": {
    "ops-agent": {
      "command": "java",
      "args": ["-jar", "/path/to/ops-agent-1.0.0.jar", "--spring.profiles.active=mcp"]
    }
  }
}
```

暴露 7 个工具：`query_logs`、`query_metrics`、`list_alerts`、`inspect_database`、`network_diagnose`（只读），`restart_service`、`scale_db_pool`（写，参数未带 `"confirmed": true` 时返回 `isError` 提示需人工确认）。

## 接口一览

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/health` | 健康检查 |
| POST | `/api/alert` | 告警接入，触发处置链 |
| GET | `/api/traces` | 历史处置记录（最近 100 条） |
| GET | `/api/confirmations` | 人工确认队列 |
| POST | `/api/confirmations/{id}/approve` | 批准并执行写操作 |
| POST | `/api/confirmations/{id}/reject` | 拒绝写操作 |

所有接口统一返回 `{code, message, data}`。

## 目录结构

```
ops-agent/
├── src/main/java/com/opsagent/
│   ├── OpsAgentApplication.java   # 启动类（Web / mcp 双模式）
│   ├── agent/                     # ReAct 循环、确认队列、诊断结果
│   ├── tool/                      # 6 类运维工具 + 读/写权限护栏（@Tool）
│   ├── mcp/                       # MCP Server（SDK 2.2.1，stdio）
│   ├── memory/                    # H2 故障记忆 + 相似检索
│   ├── llm/                       # Spring AI 根因推理 + 规则兜底
│   ├── web/                       # Controller + DTO/VO
│   └── common/                    # 统一返回、错误码、全局异常
├── src/main/resources/static/     # 黑白极简 Web 界面
├── src/test/java/com/opsagent/    # 工具权限 / 记忆 / Agent 链 / MCP / HTTP 全流程
├── docs/architecture.svg
├── Dockerfile / docker-compose.yml / .env.example
└── pom.xml
```

## 设计说明

- **为什么写操作必须人工确认**：运维 Agent 的价值是快速定位与给出计划，不是无人值守地重启生产服务。护栏做在工具层而非提示词层，模型再怎么被诱导也绕不过去。
- **为什么生成与执行分离**：LLM 只输出结构化处置计划，计划里的工具名过白名单、去重后才入队；执行权始终在人手里。
- **工具后端可替换**：演示环境无真实 ES/Prometheus/K8s，工具后端为模拟数据源；接入真实系统时替换 `OpsTools` 各方法实现即可，权限与 Agent 逻辑不变。
- **代码规范**：遵循阿里巴巴 Java 开发手册——分层、DTO/VO、统一返回体、错误码枚举、参数校验、全局异常、构造器注入、Javadoc、SLF4J 占位符日志。

## License

MIT
