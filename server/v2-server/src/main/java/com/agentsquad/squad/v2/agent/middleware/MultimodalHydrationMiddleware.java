package com.agentsquad.squad.v2.agent.middleware;

import com.agentsquad.squad.v2.bo.ChatFileReadBO;
import com.agentsquad.squad.v2.bo.ModelMultimodalParamsBO;
import com.agentsquad.squad.v2.file.ChatFileConstants;
import com.agentsquad.squad.v2.file.ImageFileContentResolver;
import com.agentsquad.squad.v2.service.ChatFileService;
import com.agentsquad.squad.v2.utils.ChatContentBlocks;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.DataBlock;
import io.agentscope.core.message.Msg;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.middleware.ModelCallInput;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 多模态文件水合中间件
 * <p>
 * 仅在模型调用时生效：扫描消息中的 squad-file:// 虚拟地址块，异步读文件并按模型参数缩放
 * 为内联图片块；无虚拟地址时零开销透传，水合全程重建消息副本，绝不修改已冻结的原生消息。
 * 超出单次图片上限的更早历史图片降级为文本占位，防止多轮对话撑爆上下文。
 */
@Slf4j
@Component
public class MultimodalHydrationMiddleware implements MiddlewareBase {
    @Resource
    private ChatFileService chatFileService;

    @Override
    public Set<ExtensionPoint> activePoints() {
        return EnumSet.of(ExtensionPoint.ON_MODEL_CALL);
    }

    @Override
    public Flux<AgentEvent> onModelCall(Agent agent, RuntimeContext context, ModelCallInput input,
                                        Function<ModelCallInput, Flux<AgentEvent>> next) {
        if (!containsSquadFile(input.messages())) {
            return next.apply(input);
        }
        long tenantId = contextTenantId(context);
        ModelMultimodalParamsBO params = contextMultimodalParams(context);
        return Mono.fromCallable(() -> hydrate(input.messages(), tenantId, params))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMapMany(hydrated -> next.apply(withMessages(input, hydrated)));
    }

    /**
     * 扫描消息是否携带 squad-file 虚拟地址块
     */
    private boolean containsSquadFile(List<Msg> messages) {
        if (messages == null) {
            return false;
        }
        for (Msg message : messages) {
            for (ContentBlock block : message.getContent()) {
                if (ChatContentBlocks.isSquadFileBlock(block)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 全量水合消息列表：只保留最近 N 张图片，更早图片与读取失败的图片降级为文本占位
     * <p>
     * 每条消息只重建一次，避免同一消息多张图片时互相覆盖水合结果。
     */
    private List<Msg> hydrate(List<Msg> messages, long tenantId, ModelMultimodalParamsBO params) {
        int maxImages = params.getMaxImagesPerCall() == null ? 1 : Math.max(1, params.getMaxImagesPerCall());
        List<int[]> positions = new ArrayList<>();
        for (int messageIndex = 0; messageIndex < messages.size(); messageIndex++) {
            List<ContentBlock> blocks = messages.get(messageIndex).getContent();
            for (int blockIndex = 0; blockIndex < blocks.size(); blockIndex++) {
                if (ChatContentBlocks.isSquadFileBlock(blocks.get(blockIndex))) {
                    positions.add(new int[]{messageIndex, blockIndex});
                }
            }
        }
        if (positions.isEmpty()) {
            return messages;
        }
        int keepFrom = Math.max(0, positions.size() - maxImages);

        Map<Integer, List<int[]>> targetsByMessage = new HashMap<>();
        for (int globalIndex = 0; globalIndex < positions.size(); globalIndex++) {
            int[] position = positions.get(globalIndex);
            targetsByMessage.computeIfAbsent(position[0], ignored -> new ArrayList<>())
                    .add(new int[]{globalIndex, position[1]});
        }

        List<Msg> hydrated = new ArrayList<>(messages);
        for (Map.Entry<Integer, List<int[]>> entry : targetsByMessage.entrySet()) {
            Msg original = messages.get(entry.getKey());
            List<ContentBlock> rebuilt = rebuildBlocks(original, entry.getValue(), keepFrom, tenantId, params);
            if (rebuilt != null) {
                hydrated.set(entry.getKey(), ChatContentBlocks.rebuild(original, rebuilt));
            }
        }
        return hydrated;
    }

    /**
     * 重建单条消息的内容块列表，无变化时返回空表示沿用原消息
     */
    private List<ContentBlock> rebuildBlocks(Msg original, List<int[]> targetPositions, int keepFrom,
                                             long tenantId, ModelMultimodalParamsBO params) {
        Map<Integer, Integer> globalIndexByBlock = new HashMap<>();
        for (int[] position : targetPositions) {
            globalIndexByBlock.put(position[1], position[0]);
        }
        List<ContentBlock> source = original.getContent();
        List<ContentBlock> rebuilt = new ArrayList<>(source.size());
        for (int index = 0; index < source.size(); index++) {
            ContentBlock block = source.get(index);
            if (!globalIndexByBlock.containsKey(index) || !ChatContentBlocks.isSquadFileBlock(block)) {
                rebuilt.add(block);
                continue;
            }
            boolean keep = globalIndexByBlock.get(index) >= keepFrom;
            String name = blockName(block);
            if (!keep) {
                rebuilt.add(ChatContentBlocks.textBlock(
                        String.format(ChatFileConstants.HISTORY_IMAGE_PLACEHOLDER, name)));
                continue;
            }
            rebuilt.add(resolveImage(block, tenantId, params, name));
        }
        return rebuilt;
    }

    /**
     * 读取平台存储文件并转换为内联图片块，读取或解析失败降级为文本占位，不让水合故障中断模型调用
     */
    private ContentBlock resolveImage(ContentBlock block, long tenantId, ModelMultimodalParamsBO params, String name) {
        String fileId = ChatContentBlocks.squadFileIdOf(block);
        try {
            ChatFileReadBO read = chatFileService.readForHydration(tenantId, fileId);
            if (read == null) {
                return ChatContentBlocks.textBlock(
                        String.format(ChatFileConstants.UNAVAILABLE_IMAGE_PLACEHOLDER, name));
            }
            return ImageFileContentResolver.INSTANCE.resolve(
                    fileId, read.getOriginalName(), read.getMimeType(), read.getContent(), params);
        } catch (RuntimeException exception) {
            log.warn("图片水合失败，fileId={}，msg={}", fileId, exception.getMessage());
            return ChatContentBlocks.textBlock(
                    String.format(ChatFileConstants.UNAVAILABLE_IMAGE_PLACEHOLDER, name));
        } catch (java.io.IOException exception) {
            log.warn("图片水合读取失败，fileId={}，msg={}", fileId, exception.getMessage());
            return ChatContentBlocks.textBlock(
                    String.format(ChatFileConstants.UNAVAILABLE_IMAGE_PLACEHOLDER, name));
        }
    }

    private String blockName(ContentBlock block) {
        if (block instanceof DataBlock dataBlock && dataBlock.getName() != null) {
            return dataBlock.getName();
        }
        return "图片";
    }

    /**
     * 构造携带水合消息的新模型调用输入
     */
    private ModelCallInput withMessages(ModelCallInput input, List<Msg> hydrated) {
        return new ModelCallInput(hydrated, input.tools(), input.options(), input.model());
    }

    /**
     * 读取运行时上下文携带的企业业务ID，缺失时回退默认企业
     */
    private long contextTenantId(RuntimeContext context) {
        Object raw = contextValue(context, ChatFileConstants.CONTEXT_TENANT_ID);
        if (raw instanceof Number number) {
            return number.longValue();
        }
        return 100001L;
    }

    /**
     * 读取运行时上下文携带的模型多模态参数，缺失时使用平台默认
     */
    private ModelMultimodalParamsBO contextMultimodalParams(RuntimeContext context) {
        Object raw = contextValue(context, ChatFileConstants.CONTEXT_MODEL_MULTIMODAL_PARAMS);
        return raw instanceof ModelMultimodalParamsBO params ? params : ModelMultimodalParamsBO.defaults();
    }

    /**
     * 读取运行时上下文值，隔离 SDK 访问签名
     */
    private Object contextValue(RuntimeContext context, String key) {
        return context.get(key);
    }
}
