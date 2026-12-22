package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.ChatFilePO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

/**
 * 聊天文件登记访问
 * <p>
 * 简单写入使用 BaseMapper；按文件ID批量读取、条件绑定对话与过期清理写在 Mapper XML。
 */
@Mapper
public interface ChatFileMapper extends BaseMapper<ChatFilePO> {
    ChatFilePO selectByFileId(@Param("fileId") String fileId);

    List<ChatFilePO> selectByFileIds(@Param("fileIds") List<String> fileIds);

    int bindToMessage(@Param("tenantId") long tenantId, @Param("userId") long userId,
                      @Param("convId") String convId, @Param("sessionId") String sessionId,
                      @Param("interactionId") String interactionId, @Param("fileIds") List<String> fileIds,
                      @Param("expiresAt") Instant expiresAt, @Param("lastUpdaterId") long lastUpdaterId);

    List<ChatFilePO> selectExpiredFiles(@Param("now") Instant now, @Param("limit") int limit);

    int markDeletedExpired(@Param("id") long id);

    int deleteTempById(@Param("fileId") String fileId, @Param("userId") long userId);
}
