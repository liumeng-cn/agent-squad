package com.agentsquad.squad.user.server;

import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.common.model.bo.CurrentUserBO;
import com.agentsquad.squad.common.utils.IdentityAssertion;
import com.agentsquad.squad.user.api.enums.ManagementUserStatus;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.api.enums.RbacStatus;
import com.agentsquad.squad.user.server.model.dto.*;
import com.agentsquad.squad.user.server.model.vo.ManagementUserVO;
import com.agentsquad.squad.user.server.model.vo.RoleVO;
import com.agentsquad.squad.user.server.service.ManagementQueryService;
import com.agentsquad.squad.user.server.service.PermissionService;
import com.agentsquad.squad.user.server.service.RoleService;
import com.agentsquad.squad.user.server.service.UserRoleService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 本地授权集成验证
 * <p>
 * 显式开启后在已迁移的本地 PostgreSQL 上验证真实 Mapper 和事务，夹具及业务变更均在测试结束时回滚。
 */
@SpringBootTest
@Transactional
@EnabledIfSystemProperty(named = "rbac.integration", matches = "true")
class RbacIntegrationTest {
    @Resource
    private JdbcTemplate jdbc;

    @Resource
    private org.mybatis.spring.SqlSessionTemplate sqlSession;

    @Resource
    private RoleService roles;

    @Resource
    private UserRoleService members;

    @Resource
    private PermissionService access;

    @Resource
    private ManagementQueryService queries;

    @AfterEach
    void clearIdentity() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void savesAuthorizationImmediatelyAndRevokesManagementWithoutChangingAccount() {
        long actor = createAccount();
        long target = createAccount();
        jdbc.update("INSERT INTO squad.sq_iam_user_role(user_id,role_id,status) VALUES (?,'role-platform-admin','ACTIVE')", actor);
        bind(target, false);
        assertFalse(access.current().isCanAccess());
        bind(actor, true);

        RoleCreateDTO create = new RoleCreateDTO();
        create.setCode("test-" + UUID.randomUUID());
        create.setName("集成验证角色");
        create.setDescription("事务回滚夹具");
        RoleVO role = roles.create(create);
        assertEquals(RbacStatus.ACTIVE, role.getStatus());
        assertTrue(role.getPermissionCodes().isEmpty());

        RoleAuthorizationDTO authorization = new RoleAuthorizationDTO();
        authorization.setMenuIds(List.of("menu-roles"));
        authorization.setPermissionCodes(List.of(PermissionCode.ROLE_QUERY.getCode()));
        authorization.setVersion(role.getVersion());
        role = roles.authorization(role.getRoleId(), authorization);
        assertEquals(1, role.getPermissionCodes().size());

        UserRolesDTO grant = new UserRolesDTO();
        grant.setRoleIds(List.of(role.getRoleId()));
        grant.setVersion(0L);
        ManagementUserVO member = members.roles(Long.toString(target), grant);
        bind(target, false);
        assertTrue(access.current().isCanAccess());
        assertTrue(access.current().getPermissionCodes().contains(PermissionCode.ROLE_QUERY.getCode()));
        assertDoesNotThrow(() -> access.require(PermissionCode.ROLE_QUERY));
        assertThrows(BusinessException.class, () -> access.require(PermissionCode.ROLE_CREATE));

        bind(actor, true);
        RbacStatusDTO disable = new RbacStatusDTO();
        disable.setVersion(member.getVersion());
        disable.setStatus(RbacStatus.DISABLED);
        member = members.status(Long.toString(target), disable);
        assertEquals(ManagementUserStatus.DISABLED, member.getStatus());
        assertEquals("ACTIVE", jdbc.queryForObject("SELECT status FROM squad.sq_iam_user WHERE user_id=?", String.class, target));
        bind(target, false);
        assertFalse(access.current().isCanAccess());

        bind(actor, true);
        ManagementPageDTO query = new ManagementPageDTO();
        query.setStatus(ManagementUserStatus.DISABLED);
        assertTrue(queries.members(query).getTotal() >= 1);
        assertTrue(queries.roles(new ManagementPageDTO()).getTotal() >= 2);
        assertTrue(queries.permissions(new ManagementPageDTO()).getTotal() >= 10);
        assertThrows(BusinessException.class, () -> members.status(Long.toString(target), disable));
    }

    @Test
    void menuOnlyAccessDoesNotCombineFunctionsAcrossRoles() {
        long target = createAccount();
        String functionRole = "test-function-" + UUID.randomUUID();
        String menuRole = "test-menu-" + UUID.randomUUID();
        for (String roleId : List.of(functionRole, menuRole)) {
            jdbc.update("INSERT INTO squad.sq_iam_role(role_id,code,name,status) VALUES (?,?,?,'ACTIVE')", roleId, roleId, "事务角色");
            jdbc.update("INSERT INTO squad.sq_iam_user_role(user_id,role_id,status) VALUES (?,?,'ACTIVE')", target, roleId);
        }
        jdbc.update("INSERT INTO squad.sq_iam_role_permission(role_id,permission_code) VALUES (?,'management:role:query')", functionRole);
        for (String menu : List.of("menu-management", "menu-roles")) {
            jdbc.update("INSERT INTO squad.sq_iam_role_menu(role_id,menu_id) VALUES (?,?)", menuRole, menu);
        }
        bind(target, false);
        assertTrue(access.current().isCanAccess());
        assertTrue(access.current().getPermissionCodes().isEmpty());
        jdbc.update("UPDATE squad.sq_iam_menu SET status='DISABLED' WHERE menu_id='menu-management'");
        sqlSession.clearCache();
        assertFalse(access.current().isCanAccess());
        assertTrue(access.current().getPermissionCodes().isEmpty());
    }

    private long createAccount() {
        Long id = jdbc.queryForObject("SELECT nextval('squad.user_business_id_seq')", Long.class);
        jdbc.update("INSERT INTO squad.sq_iam_user(user_id,username,phone) VALUES (?,?,?)", id, "rbac-test-" + id, "test-" + id);
        return id;
    }

    private void bind(long id, boolean platformAdmin) {
        CurrentUserBO user = new CurrentUserBO();
        user.setUserId(Long.toString(id));
        user.setSessionId("rbac-integration");
        user.setPlatformAdmin(platformAdmin);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(IdentityAssertion.ATTRIBUTE, user);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }
}
