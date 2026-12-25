package com.agentsquad.squad.v2.config;

import com.agentsquad.squad.v2.agent.ChatAgentFactory;
import com.agentsquad.squad.v2.agent.middleware.ChatEventBroadcastMiddleware;
import com.agentsquad.squad.v2.agent.middleware.ModelCallLoggingMiddleware;
import com.agentsquad.squad.v2.agent.tracing.FrameworkTracingMiddleware;
import com.agentsquad.squad.v2.agent.tracing.ModelIoTracingMiddleware;
import com.agentsquad.squad.v2.agent.tracing.ReasoningTracingMiddleware;
import com.agentsquad.squad.v2.agent.tracing.ToolCallTracingMiddleware;
import com.agentsquad.squad.v2.config.properties.ChatAgentProperties;
import com.agentsquad.squad.v2.config.properties.ChatStreamProperties;
import com.agentsquad.squad.v2.service.ChatEventPublisher;
import com.agentsquad.squad.v2.service.ModelCallRecorder;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.tracing.OtelTracingMiddleware;
import io.agentscope.harness.agent.HarnessAgent;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 默认聊天 Agent 配置
 * <p>
 * 通过工厂创建默认 Master，由 Spring 管理该实例的生命周期。
 */
@Configuration
@EnableConfigurationProperties({ChatAgentProperties.class, ChatStreamProperties.class})
public class ChatAgentConfiguration {
    @Resource
    private ChatAgentProperties properties;

    @Resource
    private ChatAgentFactory chatAgentFactory;

    @Resource
    private ModelCallRecorder modelCallRecorder;

    /**
     * 构建聊天与运行时共用的中间件列表
     * <p>
     * 模型调用监控独立于 Langfuse 观测，始终置于链路首位，保证观测关闭时仍有调用明细。
     */
    @Bean
    public List<MiddlewareBase> chatTracingMiddlewares(ObjectProvider<ChatEventPublisher> chatEventPublisherProvider,
                                                       Optional<OpenTelemetrySdk> observationSdk,
                                                       Optional<ModelIoTracingMiddleware> modelTracing,
                                                       Optional<ToolCallTracingMiddleware> toolTracing,
                                                       Optional<FrameworkTracingMiddleware> frameworkTracing,
                                                       Optional<ReasoningTracingMiddleware> reasoningTracing) {
        List<MiddlewareBase> middlewares = new ArrayList<>();
        middlewares.add(new ChatEventBroadcastMiddleware(chatEventPublisherProvider));
        middlewares.add(new ModelCallLoggingMiddleware(modelCallRecorder));
        if (observationSdk.isPresent() && modelTracing.isPresent()) {
            middlewares.add(new OtelTracingMiddleware(observationSdk.get()));
            middlewares.add(modelTracing.get());
            toolTracing.ifPresent(middlewares::add);
            frameworkTracing.ifPresent(middlewares::add);
            reasoningTracing.ifPresent(middlewares::add);
        }
        return List.copyOf(middlewares);
    }

    /**
     * 创建默认内置兜底 Agent
     * <p>
     * 观测启用时保持原有中间件顺序，由官方 Span 包裹业务观测中间件。
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(prefix = "agentsquad.v2.agent", name = "enabled", havingValue = "true")
    public HarnessAgent chatAgent(List<MiddlewareBase> chatTracingMiddlewares) {
        return chatAgentFactory.create(properties, List.of(), chatTracingMiddlewares);
    }
}
