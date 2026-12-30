package com.agentsquad.squad.user.server.model.po;

import com.agentsquad.squad.user.api.enums.UserStatus;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * 用户持久化模型
 * <p>
 * 所属user/user-server模块，按明确职责维护用户身份与数据边界。
 */
@Data
@TableName(value = "sq_iam_user", schema = "squad")
public class UserPO {
    /**
     * 存储主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;
    /**
     * 用户业务ID
     */
    private Long userId;
    /**
     * 所属企业业务ID，新账号默认归属默认企业
     */
    private Long tenantId = 100001L;
    /**
     * 自动生成用户名
     */
    private String username;
    /**
     * 注册手机号
     */
    private String phone;
    /**
     * 自定义昵称
     */
    private String displayName;
    /**
     * 账号状态
     */
    private UserStatus status;
    /**
     * 认证版本
     */
    private Long authVersion;
    /**
     * 资料修订号
     */
    @TableField("revision")
    private Long version;
    /**
     * 创建时间
     */
    private Instant createTime;
    /**
     * 最后更新时间
     */
    private Instant lastUpdateTime;
    /**
     * 逻辑删除时间，未删除为空
     */
    private Instant deletedAt;
}
