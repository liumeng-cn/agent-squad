package com.agentsquad.squad.v2.utils;

import com.agentsquad.squad.v2.converter.ChatFileConverter;
import com.agentsquad.squad.v2.file.ChatFileConstants;
import com.agentsquad.squad.v2.vo.ChatAttachmentVO;
import com.agentsquad.squad.v2.vo.ChatFileVO;
import io.agentscope.core.message.Base64Source;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.DataBlock;
import io.agentscope.core.message.ImageBlock;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.URLSource;
import io.agentscope.core.message.UserMessage;

import java.util.ArrayList;
import java.util.List;

/**
 * 聊天消息内容块组装
 * <p>
 * 全部 AgentScope 消息与内容块的构造集中在本类，隔离 SDK 签名差异：
 * 文本与文件统一组装为单条用户消息，图片块携带 squad-file:// 虚拟地址由水合中间件在模型调用前解析。
 */
public final class ChatContentBlocks {
    private ChatContentBlocks() {
    }

    /**
     * 组装用户消息：正文拼接文件视图内容块，正文为空时只携带文件
     */
    public static Msg userMessage(String text, List<ChatFileVO> files) {
        List<ContentBlock> blocks = new ArrayList<>();
        if (text != null && !text.isBlank()) {
            blocks.add(textBlock(text.trim()));
        }
        if (files != null) {
            for (ChatFileVO file : files) {
                blocks.add(squadFileBlock(file.getFileId(), file.getOriginalName(), file.getMimeType()));
            }
        }
        return userMessage(blocks);
    }

    /**
     * 组装用户消息
     */
    public static Msg userMessage(List<ContentBlock> blocks) {
        return new UserMessage(blocks.toArray(new ContentBlock[0]));
    }

    /**
     * 组装正文内容块
     */
    public static TextBlock textBlock(String text) {
        return TextBlock.builder().text(text).build();
    }

    /**
     * 组装携带 squad-file 虚拟地址的文件内容块
     */
    public static DataBlock squadFileBlock(String fileId, String originalName, String mimeType) {
        String url = ChatFileConstants.FILE_URL_PREFIX + fileId;
        return DataBlock.builder()
                .id(fileId)
                .name(originalName)
                .source(new URLSource(url, mimeType))
                .build();
    }

    /**
     * 组装携带内联 Base64 数据的图片内容块，供水合中间件替换虚拟地址块
     */
    public static DataBlock base64ImageBlock(String fileId, String originalName, String mimeType, byte[] content) {
        return DataBlock.builder()
                .id(fileId)
                .name(originalName)
                .source(new Base64Source(mimeType, java.util.Base64.getEncoder().encodeToString(content)))
                .build();
    }

    /**
     * 按原角色重建消息副本，绝不修改原消息实例
     */
    public static Msg rebuild(Msg original, List<ContentBlock> content) {
        return Msg.builder().role(original.getRole()).content(content).build();
    }

    /**
     * 判断内容块是否携带 squad-file 虚拟地址
     */
    public static boolean isSquadFileBlock(ContentBlock block) {
        return squadFileIdOf(block) != null;
    }

    /**
     * 提取内容块携带的 squad-file 文件业务ID，非虚拟地址块返回空
     */
    public static String squadFileIdOf(ContentBlock block) {
        if (!(block instanceof DataBlock dataBlock) || !(dataBlock.getSource() instanceof URLSource urlSource)) {
            return null;
        }
        String url = urlSource.getUrl();
        if (url == null || !url.startsWith(ChatFileConstants.FILE_URL_PREFIX)) {
            return null;
        }
        String fileId = url.substring(ChatFileConstants.FILE_URL_PREFIX.length());
        return fileId.isEmpty() ? null : fileId;
    }

    /**
     * 把图片内容块投影为消息附件摘要，只取展示元数据绝不读取二进制内容
     */
    public static ChatAttachmentVO toAttachment(ContentBlock block) {
        if (block instanceof DataBlock dataBlock) {
            return attachment(dataBlock.getId(), dataBlock.getName(), sourceMimeType(dataBlock.getSource()));
        }
        if (block instanceof ImageBlock imageBlock) {
            io.agentscope.core.message.Source source = imageBlock.getSource();
            if (source instanceof URLSource urlSource && urlSource.getUrl() != null
                    && urlSource.getUrl().startsWith(ChatFileConstants.FILE_URL_PREFIX)) {
                String fileId = urlSource.getUrl().substring(ChatFileConstants.FILE_URL_PREFIX.length());
                return attachment(fileId.isEmpty() ? null : fileId, "图片", urlSource.getMimeType());
            }
        }
        return null;
    }

    private static String sourceMimeType(io.agentscope.core.message.Source source) {
        if (source instanceof URLSource urlSource) {
            return urlSource.getMimeType();
        }
        if (source instanceof Base64Source base64Source) {
            return base64Source.getMediaType();
        }
        return null;
    }

    /**
     * 按原消息文本重建角色一致的消息，其他元数据不保留
     */
    public static Msg textMessage(MsgRole role, String text) {
        return Msg.builder().role(role).textContent(text).build();
    }

    private static ChatAttachmentVO attachment(String fileId, String name, String mimeType) {
        if (fileId == null) {
            return null;
        }
        ChatAttachmentVO attachment = new ChatAttachmentVO();
        attachment.setFileId(fileId);
        attachment.setFileName(name);
        attachment.setMimeType(mimeType);
        attachment.setPreviewUrl(ChatFileConverter.previewUrl(fileId));
        attachment.setDownloadUrl(ChatFileConverter.downloadUrl(fileId));
        return attachment;
    }
}
