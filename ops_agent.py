
"""基于 Nanobot 的智能运维助手（核心链路演示版）
ReAct 多步推理 + MCP 风格工具集 + 故障记忆 + Human-in-the-loop。
生产版：Python / Nanobot / MCP 协议 / Claude API / Prometheus / Grafana / Docker。
本演示用标准库复刻 AgentLoop、工具注册、记忆检索与高风险确认逻辑。
"""
import json, re
from dataclasses import dataclass, field

# ---------- MCP 风格工具：统一描述 + 权限分级 ----------
@dataclass
class Tool:
    name: str
    desc: str
    risk: str  # read / write（write 需人工确认）
    fn: object

LOGS = {"order-service": ["ERROR DB connection pool exhausted", "WARN slow query 2.3s"],
        "pay-service": ["INFO health ok"]}
METRICS = {"order-service": {"cpu": 0.92, "mem": 0.88, "db_active_conn": 200, "db_max_conn": 200},
           "pay-service": {"cpu": 0.35, "mem": 0.5}}

TOOLS = [
    Tool("query_logs", "查询服务日志（Elasticsearch）", "read",
         lambda svc: LOGS.get(svc, ["无日志"])),
    Tool("query_metrics", "查询监控指标（Prometheus）", "read",
         lambda svc: METRICS.get(svc, {})),
    Tool("restart_service", "重启服务（Kubernetes）", "write",
         lambda svc: f"{svc} 已重启"),
    Tool("scale_db_pool", "扩容数据库连接池", "write",
         lambda svc: f"{svc} 连接池已扩容"),
]
TOOL_MAP = {t.name: t for t in TOOLS}

# ---------- 故障记忆：现象—根因—处置，相似故障先检索 ----------
MEMORY = [{"symptom": "数据库连接池耗尽 接口超时", "root": "连接池上限不足且慢查询占连接",
           "fix": "扩容连接池并优化慢查询"}]
def recall_memory(symptom: str):
    kw = {symptom[i:i+2] for i in range(len(symptom)-1)}
    best, score = None, 0
    for m in MEMORY:
        s = len(kw & {m["symptom"][i:i+2] for i in range(len(m["symptom"])-1)})
        if s > score:
            best, score = m, s
    return best if score else None

# ---------- AgentLoop：ReAct（思考→行动→观察）+ 步数熔断 + 人工确认 ----------
@dataclass
class Agent:
    max_steps: int = 8
    confirm: object = lambda action: False  # Human-in-the-loop，默认不自动执行写操作
    trace: list = field(default_factory=list)

    def run_tool(self, name, arg):
        tool = TOOL_MAP[name]
        if tool.risk == "write" and not self.confirm(f"{name}({arg})"):
            obs = f"高风险操作 {name} 已提交人工确认，未自动执行"
            self.trace.append({"action": name, "arg": arg, "observation": obs})
            return obs
        obs = tool.fn(arg)
        self.trace.append({"action": name, "arg": arg, "observation": obs})
        return obs

    def handle_alert(self, service: str, symptom: str):
        steps = 0
        mem = recall_memory(symptom)
        self.trace.append({"thought": f"收到告警 {service}: {symptom}",
                           "memory": mem})
        logs = self.run_tool("query_logs", service); steps += 1
        metrics = self.run_tool("query_metrics", service); steps += 1
        assert steps <= self.max_steps, "超过最大步数熔断"
        # 根因推理（生产版由大模型完成，此处规则演示推理链）
        if isinstance(metrics, dict) and metrics.get("db_active_conn", 0) >= metrics.get("db_max_conn", 1):
            root = "数据库连接池打满，慢查询占用连接导致接口超时"
            plan = [("scale_db_pool", service)]
        else:
            root = "未发现资源瓶颈，建议人工排查"
            plan = []
        self.trace.append({"thought": f"根因定位：{root}"})
        for name, arg in plan:
            self.run_tool(name, arg)
        MEMORY.append({"symptom": symptom, "root": root, "fix": "见处置计划"})
        return {"service": service, "root_cause": root, "trace": self.trace}

if __name__ == "__main__":
    agent = Agent()
    result = agent.handle_alert("order-service", "接口超时 数据库连接池耗尽")
    print(json.dumps(result, ensure_ascii=False, indent=2))
