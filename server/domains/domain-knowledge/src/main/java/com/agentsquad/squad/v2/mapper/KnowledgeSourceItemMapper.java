package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.KnowledgeSourceItemPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 知识来源对象账本访问
 * <p>
 * 维护来源树节点的幂等登记、父子关系查询与失败项筛选。
 */
@Mapper
public interface KnowledgeSourceItemMapper extends BaseMapper<KnowledgeSourceItemPO> {
    List<KnowledgeSourceItemPO> selectBySource(@Param("sourceId") long sourceId);

    KnowledgeSourceItemPO selectBySourceAndObjectId(@Param("sourceId") long sourceId,
                                                    @Param("sourceObjectId") String sourceObjectId);

    List<KnowledgeSourceItemPO> selectFailedBySource(@Param("sourceId") long sourceId);

    List<KnowledgeSourceItemPO> selectByItemIds(@Param("sourceId") long sourceId,
                                                @Param("itemIds") List<Long> itemIds);

    int upsertItem(KnowledgeSourceItemPO item);

    int updateProcessResult(KnowledgeSourceItemPO item);
}
