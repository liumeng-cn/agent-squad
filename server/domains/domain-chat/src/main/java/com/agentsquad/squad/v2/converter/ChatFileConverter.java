package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.file.ChatFileConstants;
import com.agentsquad.squad.v2.model.po.ChatFilePO;
import com.agentsquad.squad.v2.model.vo.ChatAttachmentVO;
import com.agentsquad.squad.v2.model.vo.ChatFileVO;

import java.util.Map;

/**
 * 聊天文件转换
 * <p>
 * 把文件登记投影为公开视图与消息附件摘要，并组装预览、下载地址；不做业务判断与外部调用。
 */
public final class ChatFileConverter {
    private static final String PREVIEW_PATH = "/v2-server/api/v2/files/%s/preview";

    private static final String DOWNLOAD_PATH = "/v2-server/api/v2/files/%s/download";

    private ChatFileConverter() {
    }

    /**
     * 投影为文件视图
     */
    public static ChatFileVO toVO(ChatFilePO file) {
        ChatFileVO view = new ChatFileVO();
        view.setFileId(file.getFileId());
        view.setOriginalName(file.getOriginalName());
        view.setExtension(file.getExtension());
        view.setMimeType(file.getMimeType());
        view.setCategory(file.getCategory());
        view.setSizeBytes(file.getSizeBytes());
        view.setWidth(intValue(file.getMetaJson(), ChatFileConstants.META_WIDTH));
        view.setHeight(intValue(file.getMetaJson(), ChatFileConstants.META_HEIGHT));
        view.setStatus(file.getStatus() == null ? null : file.getStatus().name());
        view.setExpiresAt(file.getExpiresAt());
        view.setCreateTime(file.getCreateTime());
        view.setPreviewUrl(previewUrl(file.getFileId()));
        view.setDownloadUrl(downloadUrl(file.getFileId()));
        return view;
    }

    /**
     * 投影为消息附件摘要
     */
    public static ChatAttachmentVO toAttachment(ChatFilePO file) {
        ChatAttachmentVO attachment = new ChatAttachmentVO();
        attachment.setFileId(file.getFileId());
        attachment.setFileName(file.getOriginalName());
        attachment.setMimeType(file.getMimeType());
        attachment.setSizeBytes(file.getSizeBytes());
        attachment.setPreviewUrl(previewUrl(file.getFileId()));
        attachment.setDownloadUrl(downloadUrl(file.getFileId()));
        return attachment;
    }

    /**
     * 组装预览地址
     */
    public static String previewUrl(String fileId) {
        return String.format(PREVIEW_PATH, fileId);
    }

    /**
     * 组装下载地址
     */
    public static String downloadUrl(String fileId) {
        return String.format(DOWNLOAD_PATH, fileId);
    }

    private static Integer intValue(Map<String, Object> meta, String key) {
        if (meta == null || !(meta.get(key) instanceof Number number)) {
            return null;
        }
        return number.intValue();
    }
}
