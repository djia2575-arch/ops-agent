
from ops_agent import Agent, recall_memory
def test_root_cause():
    r = Agent().handle_alert("order-service", "接口超时 数据库连接池耗尽")
    assert "连接池" in r["root_cause"]
def test_write_needs_confirm():
    agent = Agent(confirm=lambda a: False)
    obs = agent.run_tool("restart_service", "order-service")
    assert "人工确认" in obs
def test_memory_recall():
    assert recall_memory("连接池耗尽") is not None
