package com.agentsquad.squad;

import com.agentsquad.squad.common.web.GlobalExceptionHandler;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;

/**
 * 高频对话运行时启动入口（app-runtime）
 * <p>
 * 专注承载 Chat 会话、SSE 事件流、HITL、TurnLease、聊天文件、AgentScope 编排与在线向量召回。
 */
@Import(GlobalExceptionHandler.class)
@SpringBootApplication
@ComponentScan(basePackages = {"com.agentsquad.squad.controller", "com.agentsquad.squad.v2"})
public class AgentSquadV2Application {
    public static void main(String[] args) {
        SpringApplication.run(AgentSquadV2Application.class, args);
    }
}
