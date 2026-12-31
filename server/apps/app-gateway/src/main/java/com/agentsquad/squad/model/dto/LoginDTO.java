package com.agentsquad.squad.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 账号登录请求
 * <p>
 * 所属网关认证模块，支持中国大陆手机号或系统账号名（如 admin）登录，身份及请求准入统一在网关裁决。
 */
@Data
public class LoginDTO {
    /**
     * 中国大陆手机号或系统账号名（如 admin）
     */
    @NotBlank
    @Pattern(regexp = "(1[3-9][0-9]{9}|[a-zA-Z][a-zA-Z0-9_-]{2,31})")
    private String phone;
    /**
     * 测试验证码
     */
    @NotBlank
    private String verificationCode;
}
