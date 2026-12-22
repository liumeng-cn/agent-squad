package com.agentsquad.squad.worker;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 离线重任务服务启动入口（app-worker）
 * <p>
 * 承载知识库文档解析/切片/向量入库看门狗与过期聊天文件清理任务，不对外暴露业务 HTTP 控制器。
 */
@EnableScheduling
@SpringBootApplication
@ComponentScan(
        basePackages = "com.agentsquad.squad.v2",
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.REGEX,
                pattern = "com\\.agentsquad\\.squad\\.v2\\.controller\\..*"
        )
)
@MapperScan("com.agentsquad.squad.v2.mapper")
public class WorkerApplication {
    public static void main(String[] args) {
        SpringApplication.run(WorkerApplication.class, args);
    }
}
