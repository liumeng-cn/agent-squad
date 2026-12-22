package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.v2.model.dto.ChatAnswerDTO;
import com.agentsquad.squad.v2.model.dto.ChatInterruptDTO;
import com.agentsquad.squad.v2.model.dto.ChatMessageDTO;
import com.agentsquad.squad.v2.model.dto.ChatResumeDTO;
import com.agentsquad.squad.v2.service.*;
import com.agentsquad.squad.v2.model.vo.ChatReceiptVO;
import com.agentsquad.squad.v2.model.vo.ChatSessionVO;
import com.agentsquad.squad.v2.model.vo.WorkspaceBootstrapVO;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

/**
 * 聊天接口
 * <p>
 * 发送、停止、继续和订阅按业务对话标识定位，先核对目录归属再进入原生执行链路。
 */
@RestController
@RequestMapping("/api/v2/chat")
public class ChatController {
    @Resource
    private ChatService chatService;

    @Resource
    private ChatInteractionService chatInteractionService;

    @Resource
    private ChatRuntimeService chatRuntimeService;

    @Resource
    private ChatEventStreamService chatEventStreamService;

    @Resource
    private ChatWorkspaceService chatWorkspaceService;

    /**
     * 发送消息
     * <p>
     * 输入受理后唤醒该对话的订阅轮询，避免空闲慢轮询延迟推送。
     */
    @PostMapping("/messages")
    public ApiResult<ChatReceiptVO> send(@Valid @RequestBody ChatMessageDTO request) {
        ChatReceiptVO receipt = chatService.send(request);
        chatEventStreamService.wake(request.getConvId());
        return ApiResult.success(receipt);
    }

    /**
     * 工作台初始化
     */
    @GetMapping("/workspace/bootstrap")
    public ApiResult<WorkspaceBootstrapVO> bootstrap() {
        return ApiResult.success(chatWorkspaceService.bootstrap());
    }

    /**
     * 获取会话消息
     */
    @GetMapping("/convs/{convId}/session")
    public ApiResult<ChatSessionVO> session(@PathVariable String convId) {
        return ApiResult.success(chatRuntimeService.read(convId));
    }

    /**
     * 订阅会话消息
     */
    @GetMapping(value = "/convs/{convId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> events(@PathVariable String convId) {
        return chatEventStreamService.subscribe(convId);
    }

    /**
     * 停止会话执行
     */
    @PostMapping("/interruptions")
    public ApiResult<Boolean> interrupt(@Valid @RequestBody ChatInterruptDTO request) {
        boolean accepted = chatService.interrupt(request);
        chatEventStreamService.wake(request.getConvId());
        return ApiResult.success(accepted);
    }

    /**
     * 继续会话执行
     */
    @PostMapping("/resumptions")
    public ApiResult<String> resume(@Valid @RequestBody ChatResumeDTO request) {
        String commandId = chatService.resume(request);
        chatEventStreamService.wake(request.getConvId());
        return ApiResult.success(commandId);
    }

    /**
     * 回答待答问题
     */
    @PostMapping("/answers")
    public ApiResult<String> answer(@Valid @RequestBody ChatAnswerDTO request) {
        String commandId = chatInteractionService.answer(request);
        chatEventStreamService.wake(request.getConvId());
        return ApiResult.success(commandId);
    }
}
