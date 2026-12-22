package com.agentsquad.squad.v2;

import com.agentsquad.squad.common.web.GlobalExceptionHandler;
import com.agentsquad.squad.v2.controller.AgentConfigController;
import com.agentsquad.squad.v2.controller.KnowledgeController;
import com.agentsquad.squad.v2.controller.KnowledgeDocController;
import com.agentsquad.squad.v2.controller.KnowledgeIndexController;
import com.agentsquad.squad.v2.controller.KnowledgeSegmentController;
import com.agentsquad.squad.v2.controller.McpServerConfigController;
import com.agentsquad.squad.v2.controller.ModelCallMonitorController;
import com.agentsquad.squad.v2.controller.ModelConfigController;
import com.agentsquad.squad.v2.controller.SkillController;
import com.agentsquad.squad.v2.controller.TenantConfigController;
import com.agentsquad.squad.v2.controller.ToolConfigController;
import com.agentsquad.squad.v2.scheduler.ChatFileCleanupJob;
import com.agentsquad.squad.v2.scheduler.KnowledgeIndexWatchdog;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;

/**
 * 高频对话运行时启动入口（app-runtime）
 * <p>
 * 专注承载 Chat 会话、SSE 事件流、HITL、TurnLease、聊天文件、AgentScope 编排与在线向量召回；
 * 排除管理面控制器与离线批处理任务，保证在线对话低延迟与独立扩缩容。
 */
@Import(GlobalExceptionHandler.class)
@SpringBootApplication
@ComponentScan(
        basePackages = "com.agentsquad.squad.v2",
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {
                        AgentConfigController.class,
                        ModelConfigController.class,
                        McpServerConfigController.class,
                        ToolConfigController.class,
                        TenantConfigController.class,
                        KnowledgeController.class,
                        KnowledgeDocController.class,
                        KnowledgeIndexController.class,
                        KnowledgeSegmentController.class,
                        SkillController.class,
                        ModelCallMonitorController.class,
                        KnowledgeIndexWatchdog.class,
                        ChatFileCleanupJob.class
                }
        )
)
public class AgentSquadV2Application {
    public static void main(String[] args) {
        SpringApplication.run(AgentSquadV2Application.class, args);
    }
}
