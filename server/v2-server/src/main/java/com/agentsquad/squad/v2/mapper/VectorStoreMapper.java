package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.po.VectorStorePO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 向量库配置访问
 * <p>
 * 简单读写使用 BaseMapper；列表、带修订号的条件更新与逻辑删除写在 Mapper XML。
 */
@Mapper
public interface VectorStoreMapper extends BaseMapper<VectorStorePO> {
    List<VectorStorePO> selectActiveList(@Param("tenantId") Long tenantId);

    VectorStorePO selectActiveById(@Param("vectorStoreId") long vectorStoreId, @Param("tenantId") Long tenantId);

    int updateByRevision(VectorStorePO store);

    int updateStatusByRevision(VectorStorePO store);

    int softDeleteByRevision(VectorStorePO store);
}
