package com.agentsquad.squad.common.web;

import com.agentsquad.squad.common.exceptions.ExceptionResolver;
import com.agentsquad.squad.common.model.ApiResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.io.IOException;

/**
 * 统一异常出口
 * <p>
 * MVC接口和过滤器复用同一异常规则，Gateway保留协议适配但复用common映射
 */
@Slf4j
@RestControllerAdvice
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class GlobalExceptionHandler {
    @Resource
    private ObjectMapper mapper;

    /**
     * 处理接口异常
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResult<Void>> handle(Exception exception) {
        var error = ExceptionResolver.resolve(exception);
        // 5xx 异常保留完整堆栈便于排查，响应不暴露原始异常细节
        if (error.getStatus() >= 500) {
            log.error("服务处理异常", exception);
        }
        return ResponseEntity.status(error.getStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .header("Cache-Control", "no-store")
                .body(ApiResult.error(error.getCode(), error.getMessage()));
    }

    /**
     * 处理过滤异常
     */
    public void write(HttpServletResponse response, Exception exception) throws IOException {
        var error = ExceptionResolver.resolve(exception);
        response.setStatus(error.getStatus());
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        mapper.writeValue(response.getOutputStream(), ApiResult.error(error.getCode(), error.getMessage()));
    }
}
