package com.agentsquad.squad.v2;

import com.agentsquad.squad.v2.agent.middleware.MultimodalHydrationMiddleware;
import com.agentsquad.squad.v2.bo.ChatFileReadBO;
import com.agentsquad.squad.v2.bo.ModelMultimodalParamsBO;
import com.agentsquad.squad.v2.file.ChatFileConstants;
import com.agentsquad.squad.v2.service.ChatFileService;
import com.agentsquad.squad.v2.utils.ChatContentBlocks;
import com.agentsquad.squad.v2.vo.ChatFileVO;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.message.Base64Source;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.DataBlock;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.middleware.ModelCallInput;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 多模态水合中间件单元测试
 * <p>
 * 覆盖无虚拟地址零开销透传、水合重建不污染原消息、超出图片上限降级与读取失败占位。
 */
class MultimodalHydrationMiddlewareTest {
    private static final long TENANT_ID = 100001L;

    private ChatFileService chatFileService;

    private MultimodalHydrationMiddleware middleware;

    @BeforeEach
    void setUp() {
        chatFileService = mock(ChatFileService.class);
        middleware = new MultimodalHydrationMiddleware();
        ReflectionTestUtils.setField(middleware, "chatFileService", chatFileService);
    }

    @Test
    void passesThroughWhenNoSquadFileBlocks() {
        ModelCallInput input = inputOf(List.of(ChatContentBlocks.userMessage("纯文本", List.of())));

        List<AgentEvent> events = middleware.onModelCall(null, null, input,
                        next -> Flux.just(mock(AgentEvent.class)))
                .collectList().block();

        assertThat(events).hasSize(1);
        verifyNoInteractions(chatFileService);
    }

    @Test
    void hydratesSquadFileBlocksIntoBase64Images() throws Exception {
        when(chatFileService.readForHydration(TENANT_ID, "f1"))
                .thenReturn(new ChatFileReadBO("a.png", "image/png", png(32, 32)));
        RuntimeContext context = contextWith(TENANT_ID, ModelMultimodalParamsBO.defaults());
        List<Msg> messages = List.of(userMessage("看图", "f1", "a.png"));

        AtomicReference<List<Msg>> forwarded = new AtomicReference<>();
        List<AgentEvent> events = middleware.onModelCall(null, context, inputOf(messages), input -> {
            forwarded.set(input.messages());
            return Flux.just(mock(AgentEvent.class));
        }).collectList().block();

        assertThat(events).hasSize(1);
        List<Msg> hydrated = forwarded.get();
        assertThat(hydrated).isNotSameAs(messages);
        assertThat(hydrated).hasSize(1);
        ContentBlock block = hydrated.get(0).getContent().get(1);
        assertThat(block).isInstanceOf(DataBlock.class);
        assertThat(((DataBlock) block).getSource()).isInstanceOf(Base64Source.class);
    }

    @Test
    void degradesOldestImagesToPlaceholderWhenExceedingMaxImages() {
        when(chatFileService.readForHydration(anyLong(), anyString()))
                .thenReturn(new ChatFileReadBO("img.png", "image/png", png(16, 16)));
        ModelMultimodalParamsBO params = ModelMultimodalParamsBO.defaults();
        params.setMaxImagesPerCall(2);
        RuntimeContext context = contextWith(TENANT_ID, params);
        List<Msg> messages = List.of(
                userMessage("第一张", "f1", "a.png"),
                userMessage("第二张", "f2", "b.png"),
                userMessage("第三张", "f3", "c.png"));

        AtomicReference<List<Msg>> forwarded = new AtomicReference<>();
        middleware.onModelCall(null, context, inputOf(messages), input -> {
            forwarded.set(input.messages());
            return Flux.empty();
        }).collectList().block();

        List<Msg> hydrated = forwarded.get();
        assertThat(hydrated).hasSize(3);
        // 最早的一张超出上限，降级为历史图片占位文本
        assertThat(hydrated.get(0).getContent().get(1)).isInstanceOf(TextBlock.class);
        assertThat(((TextBlock) hydrated.get(0).getContent().get(1)).getText())
                .isEqualTo("[历史图片: a.png]");
        assertThat(hydrated.get(1).getContent().get(1)).isInstanceOf(DataBlock.class);
        assertThat(hydrated.get(2).getContent().get(1)).isInstanceOf(DataBlock.class);
    }

    @Test
    void missingFileDegradesToUnavailablePlaceholder() {
        when(chatFileService.readForHydration(TENANT_ID, "f1")).thenReturn(null);
        RuntimeContext context = contextWith(TENANT_ID, ModelMultimodalParamsBO.defaults());
        List<Msg> messages = List.of(userMessage("看图", "f1", "a.png"));

        AtomicReference<List<Msg>> forwarded = new AtomicReference<>();
        middleware.onModelCall(null, context, inputOf(messages), input -> {
            forwarded.set(input.messages());
            return Flux.empty();
        }).collectList().block();

        ContentBlock block = forwarded.get().get(0).getContent().get(1);
        assertThat(block).isInstanceOf(TextBlock.class);
        assertThat(((TextBlock) block).getText()).isEqualTo("[图片不可用: a.png]");
    }

    @Test
    void keepsOriginalMessagesUntouchedAfterHydration() {
        when(chatFileService.readForHydration(TENANT_ID, "f1"))
                .thenReturn(new ChatFileReadBO("a.png", "image/png", png(16, 16)));
        RuntimeContext context = contextWith(TENANT_ID, ModelMultimodalParamsBO.defaults());
        List<Msg> messages = List.of(userMessage("看图", "f1", "a.png"));
        Msg original = messages.get(0);

        middleware.onModelCall(null, context, inputOf(messages), input -> Flux.empty())
                .collectList().block();

        // 原消息仍是 squad-file 虚拟地址块，未被水合污染
        ContentBlock block = original.getContent().get(1);
        assertThat(block).isInstanceOf(DataBlock.class);
        assertThat(ChatContentBlocks.squadFileIdOf(block)).isEqualTo("f1");
    }

    private static Msg userMessage(String text, String fileId, String name) {
        ChatFileVO file = new ChatFileVO();
        file.setFileId(fileId);
        file.setOriginalName(name);
        file.setMimeType("image/png");
        return ChatContentBlocks.userMessage(text, List.of(file));
    }

    private static ModelCallInput inputOf(List<Msg> messages) {
        return new ModelCallInput(messages, List.of(), GenerateOptions.builder().build(), mock(Model.class));
    }

    private static RuntimeContext contextWith(long tenantId, ModelMultimodalParamsBO params) {
        RuntimeContext context = mock(RuntimeContext.class);
        when(context.get(ChatFileConstants.CONTEXT_TENANT_ID)).thenReturn(tenantId);
        when(context.get(ChatFileConstants.CONTEXT_MODEL_MULTIMODAL_PARAMS)).thenReturn(params);
        return context;
    }

    private static byte[] png(int width, int height) {
        try {
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics();
            graphics.setColor(Color.GREEN);
            graphics.fillRect(0, 0, width, height);
            graphics.dispose();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        } catch (Exception exception) {
            throw new IllegalStateException("测试图片生成失败", exception);
        }
    }
}
