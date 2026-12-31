package com.agentsquad.squad.agent.middleware;

import com.agentsquad.squad.model.bo.ModelCallRecordBO;
import com.agentsquad.squad.enums.ModelCallScene;
import com.agentsquad.squad.enums.ModelCallStatus;
import com.agentsquad.squad.enums.ModelCallType;
import com.agentsquad.squad.service.ModelCallRecorder;
import com.agentsquad.squad.utils.TenantContextUtils;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.ModelCallEndEvent;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.middleware.ModelCallInput;
import io.agentscope.core.model.ChatUsage;
import reactor.core.publisher.Flux;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.Function;

/**
 * 模型调用监控中间件
 * <p>
 * 在模型调用扩展点统计真实 Token 与耗时，交给旁路记录器异步落库；
 * 不改动事件流语义，不记录消息正文、密钥与推理内容。
 */
public class ModelCallLoggingMiddleware implements MiddlewareBase {
    private final ModelCallRecorder recorder;

    public ModelCallLoggingMiddleware(ModelCallRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public Set<ExtensionPoint> activePoints() {
        return EnumSet.of(ExtensionPoint.ON_MODEL_CALL);
    }

    @Override
    public Flux<AgentEvent> onModelCall(Agent agent, RuntimeContext context, ModelCallInput input,
                                        Function<ModelCallInput, Flux<AgentEvent>> next) {
        return Flux.defer(() -> {
            long startedAt = System.currentTimeMillis();
            ModelCallRecordBO record = new ModelCallRecordBO();
            record.setTenantId(resolveTenantId(context));
            record.setModelName(input.model() == null ? "" : input.model().getModelName());
            record.setCallType(ModelCallType.CHAT);
            record.setScene(ModelCallScene.AGENT_CHAT);
            return next.apply(input)
                    .doOnNext(event -> absorbUsage(event, record))
                    .doOnComplete(() -> finish(record, startedAt))
                    .doOnError(error -> {
                        record.setStatus(ModelCallStatus.ERROR);
                        record.setErrorMessage(error.getMessage() == null ? "" : error.getMessage());
                        finish(record, startedAt);
                    })
                    .doOnCancel(() -> finish(record, startedAt));
        });
    }

    private long resolveTenantId(RuntimeContext context) {
        if (context != null) {
            Object raw = context.get("squad.tenantId");
            if (raw instanceof Number number && number.longValue() > 0) {
                return number.longValue();
            }
            if (raw instanceof String text && !text.isBlank()) {
                try {
                    return Long.parseLong(text.trim());
                } catch (NumberFormatException ignored) {
                    // 回退请求上下文租户
                }
            }
        }
        return TenantContextUtils.currentTenantId();
    }

    /**
     * 从模型结束事件读取用量
     */
    private void absorbUsage(AgentEvent event, ModelCallRecordBO record) {
        if (!(event instanceof ModelCallEndEvent end)) {
            return;
        }
        ChatUsage usage = end.getUsage();
        if (usage == null) {
            return;
        }
        record.setInputToken(usage.getInputTokens());
        record.setOutputToken(usage.getOutputTokens());
        record.setTotalToken(usage.getInputTokens() + usage.getOutputTokens());
    }

    /**
     * 补齐耗时并交给记录器
     */
    private void finish(ModelCallRecordBO record, long startedAt) {
        record.setDurationMs(System.currentTimeMillis() - startedAt);
        recorder.record(record);
    }
}
