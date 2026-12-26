package com.agentsquad.squad;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 高频对话运行时启动入口（app-runtime）
 * <p>
 * 专注承载 Chat 会话、SSE 事件流、HITL、TurnLease、聊天文件、AgentScope 编排与在线向量召回。
 */
@SpringBootApplication
public class RuntimeApplication {
    public static void main(String[] args) {
        SpringApplication.run(RuntimeApplication.class, args);
    }
}
