package com.agentsquad.squad.v2.model.bo;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.Instant;

/**
 * 租户飞书应用令牌缓存项
 * <p>
 * 按租户与应用标识隔离保存已换取的 tenant_access_token 及其安全过期时间。
 */
@Data
@AllArgsConstructor
public class CachedFeishuTokenBO {
    private String token;
    private Instant expireAt;
}
