package com.agentsquad.squad.v2.agent.middleware;

import com.agentsquad.squad.v2.model.bo.ModelCallRecordBO;
import com.agentsquad.squad.v2.enums.ModelCallScene;
import com.agentsquad.squad.v2.enums.ModelCallStatus;
import com.agentsquad.squad.v2.enums.ModelCallType;
import com.agentsquad.squad.v2.service.ModelCallRecorder;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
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
            record.setTenantId(TenantContextUtils.currentTenantId());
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
