package com.agentsquad.squad.user.server.annotation;

import com.agentsquad.squad.user.api.enums.PermissionCode;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 管理接口方法级权限声明
 * <p>
 * 标注在控制器方法上，由 {@code PermissionInterceptor} 在请求进入前直接校验当前用户是否具备指定功能权限，
 * 取代 URL 正则路由表与跨服务鉴权 RPC。
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {
    PermissionCode value();
}
