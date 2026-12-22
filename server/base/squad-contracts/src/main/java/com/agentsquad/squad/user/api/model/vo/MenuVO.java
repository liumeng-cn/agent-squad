package com.agentsquad.squad.user.api.model.vo;

import com.agentsquad.squad.user.api.enums.MenuType;
import com.agentsquad.squad.user.api.enums.RbacStatus;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 菜单授权节点
 * <p>
 * 用户管理模块菜单授权数据，区分目录结构与可执行功能。
 */
@Data
public class MenuVO {
    /**
     * 菜单业务标识
     */
    private String menuId;
    /**
     * 父菜单业务标识
     */
    private String parentMenuId;
    /**
     * 菜单编码
     */
    private String code;
    /**
     * 菜单名称
     */
    private String name;
    /**
     * 节点类型
     */
    private MenuType type;
    /**
     * 已注册路由名称
     */
    private String routeName;
    /**
     * 页面路径
     */
    private String routePath;
    /**
     * 图标名称
     */
    private String icon;
    /**
     * 排序
     */
    private Integer sortOrder;
    /**
     * 目录状态
     */
    private RbacStatus status;
    /**
     * 是否可分配
     */
    private boolean selectable;
    /**
     * 禁选原因
     */
    private String disabledReason;
    /**
     * 子菜单
     */
    private List<MenuVO> children = new ArrayList<>();
    /**
     * 页面功能
     */
    private List<MenuFunctionVO> functions = new ArrayList<>();
}
