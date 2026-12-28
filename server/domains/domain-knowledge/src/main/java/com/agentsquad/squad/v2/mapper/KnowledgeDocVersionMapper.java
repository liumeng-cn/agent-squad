package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.KnowledgeDocVersionPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 文档版本访问
 * <p>
 * 负责版本列表、草稿创建和带预期状态的发布迁移，不承载业务判断。
 */
@Mapper
public interface KnowledgeDocVersionMapper extends BaseMapper<KnowledgeDocVersionPO> {
    List<KnowledgeDocVersionPO> selectByDocId(@Param("docId") long docId, @Param("tenantId") long tenantId);

    KnowledgeDocVersionPO selectLatest(@Param("docId") long docId, @Param("tenantId") long tenantId);

    KnowledgeDocVersionPO selectActiveById(@Param("docVersionId") long docVersionId, @Param("tenantId") long tenantId);

    int updateStatus(@Param("version") KnowledgeDocVersionPO version,
                     @Param("expectedStatus") String expectedStatus);
}
