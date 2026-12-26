package com.agentsquad.squad.user.api.client;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.common.utils.IdentityAssertion;
import com.agentsquad.squad.user.api.model.dto.AccountQueryDTO;
import com.agentsquad.squad.user.api.model.vo.ManagementAccessVO;
import com.agentsquad.squad.user.api.model.vo.UserAccountVO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

/**
 * 用户服务跨服务调用契约
 * <p>
 * 所属 squad-contracts 模块，供网关查询账号认证事实与管理准入视图。
 */
@FeignClient(name = "user-server", path = "${services.admin.path:/admin}", url = "${services.admin.url:http://127.0.0.1:18083}")
public interface UserClient {
    /**
     * 查询用户账号
     */
    @PostMapping("/internal/users/account-query")
    ApiResult<UserAccountVO> query(@RequestBody AccountQueryDTO request);

    /**
     * 获取用户信息
     */
    @GetMapping("/internal/users/{userId}/auth")
    ApiResult<UserAccountVO> auth(@PathVariable("userId") String userId);

    /**
     * 查询管理准入
     */
    @GetMapping("/users/me/management-access")
    ApiResult<ManagementAccessVO> managementAccess(@RequestHeader(IdentityAssertion.HEADER) String assertion);
}
