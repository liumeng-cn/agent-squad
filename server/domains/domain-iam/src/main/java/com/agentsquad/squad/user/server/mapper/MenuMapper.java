package com.agentsquad.squad.user.server.mapper;

import com.agentsquad.squad.user.server.model.bo.MenuBO;
import com.agentsquad.squad.user.server.model.bo.MenuFunctionBO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 菜单授权数据访问
 * <p>
 * 查询目录与角色生效菜单，批量替换由角色事务统一控制。
 */
@Mapper
public interface MenuMapper {
    List<MenuBO> catalog();

    List<MenuFunctionBO> functions();

    List<String> roleMenus(@Param("roleId") String roleId);

    List<String> effectiveMenus(@Param("userId") Long userId);

    int deleteRoleMenus(@Param("roleId") String roleId);

    int insertRoleMenus(@Param("roleId") String roleId, @Param("menuIds") List<String> menuIds, @Param("actor") Long actor);

    int touchRole(@Param("roleId") String roleId, @Param("version") Long version, @Param("actor") Long actor);
}
