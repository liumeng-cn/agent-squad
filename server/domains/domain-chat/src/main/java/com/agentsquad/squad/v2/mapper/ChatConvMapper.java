package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.ChatConvPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;

/**
 * 对话目录访问
 * <p>
 * 简单单表操作使用 MyBatis-Plus 自带方法；标题改名按版本条件更新，使用原子 SQL。
 */
@Mapper
public interface ChatConvMapper extends BaseMapper<ChatConvPO> {

    /**
     * 幂等建档，唯一键冲突时不写入也不污染当前事务
     */
    int insertIfAbsent(ChatConvPO conv);

    /**
     * 按版本更新对话标题
     */
    int updateTitle(ChatConvPO conv);

    /**
     * 显式写入归档时间，传 null 表示取消归档
     */
    int updateArchiveTime(@Param("id") Long id, @Param("userId") Long userId, @Param("archivedAt") Instant archivedAt);
}
