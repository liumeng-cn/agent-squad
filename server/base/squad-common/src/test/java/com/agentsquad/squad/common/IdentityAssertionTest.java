package com.agentsquad.squad.common;

import com.agentsquad.squad.common.model.bo.CurrentUserBO;
import com.agentsquad.squad.common.utils.IdentityAssertion;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 分布式身份可信边界测试
 * <p>
 * 验证请求路径、目标服务、所属企业和签名不可替换。
 */
class IdentityAssertionTest {
    private final String key = "test-internal-key-32-characters-long";

    @Test
    void bindsSubjectAudienceAndRequest() {
        CurrentUserBO user = new CurrentUserBO();
        user.setUserId("100000");
        user.setSessionId("session");
        String token = IdentityAssertion.sign(user, "user-server", "GET", "/api/v2/users/me", key);
        assertEquals("100000", IdentityAssertion.verify(token, "user-server", "GET", "/api/v2/users/me", key).getUserId());
        assertThrows(IllegalArgumentException.class, () -> IdentityAssertion.verify(token, "v2-server", "GET", "/api/v2/users/me", key));
        assertThrows(IllegalArgumentException.class, () -> IdentityAssertion.verify(token, "user-server", "PATCH", "/api/v2/users/me", key));
        assertThrows(IllegalArgumentException.class, () -> IdentityAssertion.verify(token, "user-server", "GET", "/other", key));
        assertThrows(IllegalArgumentException.class, () -> IdentityAssertion.verify(token + "bad", "user-server", "GET", "/api/v2/users/me", key));
        assertThrows(IllegalArgumentException.class, () -> IdentityAssertion.verify(null, "user-server", "GET", "/api/v2/users/me", key));
    }

    @Test
    void bindsTenantAndRejectsTamper() {
        CurrentUserBO user = new CurrentUserBO();
        user.setUserId("100000");
        user.setSessionId("session");
        user.setTenantId("200002");
        String token = IdentityAssertion.sign(user, "user-server", "GET", "/api/v2/users/me", key);
        CurrentUserBO verified = IdentityAssertion.verify(token, "user-server", "GET", "/api/v2/users/me", key);
        assertEquals("200002", verified.getTenantId());

        // 篡改租户位后签名不匹配，必须验签失败
        String[] parts = token.split("\\.", -1);
        String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
        String tampered = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.replace("|200002|", "|300003|").getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class,
                () -> IdentityAssertion.verify(tampered + "." + parts[1], "user-server", "GET", "/api/v2/users/me", key));
    }

    @Test
    void defaultsTenantWhenAbsent() {
        CurrentUserBO user = new CurrentUserBO();
        user.setUserId("100000");
        user.setSessionId("session");
        user.setTenantId(null);
        String token = IdentityAssertion.sign(user, "user-server", "GET", "/api/v2/users/me", key);
        assertEquals("100001", IdentityAssertion.verify(token, "user-server", "GET", "/api/v2/users/me", key).getTenantId());
    }

    @Test
    void acceptsLegacySixSegmentPayload() throws Exception {
        String text = String.join("|", "100000", "session", "user-server", "GET", "/api/v2/users/me",
                Long.toString(Instant.now().getEpochSecond() + 30));
        String payload = Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.US_ASCII)));
        CurrentUserBO verified = IdentityAssertion.verify(payload + "." + signature, "user-server", "GET", "/api/v2/users/me", key);
        assertEquals("100000", verified.getUserId());
        assertEquals("100001", verified.getTenantId());
    }
}
