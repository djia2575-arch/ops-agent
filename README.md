
# 基于 Nanobot 的智能运维助手（AI Agent / MCP）

告警进来后，Agent 自主查日志、看指标、定位根因并给出修复建议，高风险操作人工确认。

## 架构
```
告警 → AgentLoop(ReAct 多步推理) → Function Calling 选工具
    → 6 个 MCP Server：日志(Elasticsearch) / 监控(Prometheus) / 告警(PagerDuty)
                       / 部署(Kubernetes) / 数据库巡检 / 网络诊断
    → 根因定位 → 修复建议(Human-in-the-loop) → 故障经验沉淀为长期记忆
```

## 核心设计
- **Agent 推理**：ReAct 闭环——意图识别与任务拆解 → 工具调用查日志指标 → 反思纠错 → 根因定位；
  最大步数与超时熔断防死循环。
- **MCP 工具与 Skills**：运维能力封装为 MCP Server，统一工具描述与权限护栏（读/写分级，
  写操作人工确认）；按故障类型沉淀 Skills 渐进披露加载。
- **记忆与可观测**：历史故障按“现象—根因—处置”结构化持久化，相似故障先检索再推理；
  多轮上下文压缩控制 Token；全链路 Trace 记录工具调用与推理轨迹，失败可恢复、可回放。

## 运行演示（核心链路，标准库实现）
```bash
python ops_agent.py     # 模拟连接池耗尽告警的完整处置链
pytest -q
```
生产版技术栈：Python / Nanobot / MCP 协议 / Claude API / Prometheus / Grafana / Docker / Redis。
