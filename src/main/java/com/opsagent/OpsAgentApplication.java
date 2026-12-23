package com.opsagent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** 智能运维助手启动类：默认 Web 模式，mcp profile 为 stdio MCP Server。 */
@SpringBootApplication
public class OpsAgentApplication {
    public static void main(String[] args) {
        SpringApplication.run(OpsAgentApplication.class, args);
    }
}
