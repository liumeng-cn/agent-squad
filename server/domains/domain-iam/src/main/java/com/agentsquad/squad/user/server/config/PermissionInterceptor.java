package com.agentsquad.squad.user.server.config;

import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.user.server.service.PermissionService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 方法级管理权限拦截器
 * <p>
 * 拦截标注了 {@link RequirePermission} 的接口方法，复用 {@link PermissionService#require} 就地校验生效权限。
 */
@Component
public class PermissionInterceptor implements HandlerInterceptor {
    @Resource
    private PermissionService permissionService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod method) {
            RequirePermission annotation = method.getMethodAnnotation(RequirePermission.class);
            if (annotation != null) {
                permissionService.require(annotation.value());
            }
        }
        return true;
    }
}
