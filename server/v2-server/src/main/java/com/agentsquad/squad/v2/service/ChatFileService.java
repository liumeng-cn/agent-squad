package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.common.utils.UUIDUtils;
import com.agentsquad.squad.v2.bo.CategoryFilePolicyBO;
import com.agentsquad.squad.v2.bo.ChatFileContentBO;
import com.agentsquad.squad.v2.bo.ChatFileReadBO;
import com.agentsquad.squad.v2.bo.FilePolicyBO;
import com.agentsquad.squad.v2.bo.GlobalFileLimitBO;
import com.agentsquad.squad.v2.config.properties.ChatFileProperties;
import com.agentsquad.squad.v2.converter.ChatFileConverter;
import com.agentsquad.squad.v2.enums.ChatFileStatus;
import com.agentsquad.squad.v2.enums.FileCategory;
import com.agentsquad.squad.v2.file.ChatFileConstants;
import com.agentsquad.squad.v2.file.FileStorageAdapter;
import com.agentsquad.squad.v2.mapper.ChatFileMapper;
import com.agentsquad.squad.v2.po.ChatFilePO;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.utils.FileMagicNumbers;
import com.agentsquad.squad.v2.utils.ImageDimensions;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
import com.agentsquad.squad.v2.vo.ChatFileVO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 聊天文件服务
 * <p>
 * 文件全生命周期：上传校验与登记、绑定对话、预览下载、临时文件删除与过期清理；
 * 水合读取供多模态中间件在模型调用前按租户拉取原始文件。
 */
@Slf4j
@Service
public class ChatFileService {
    /**
     * 单批过期清理的文件数
     */
    private static final int CLEANUP_BATCH_SIZE = 100;

    @Resource
    private ChatFileProperties fileProperties;

    @Resource
    private FileStorageAdapter fileStorage;

    @Resource
    private ChatFileMapper chatFileMapper;

    @Resource
    private TenantConfigService tenantConfigService;

    /**
     * 上传图片文件
     * <p>
     * 校验平台与企业开关、扩展名白名单、字节魔数与尺寸限制后落盘登记为临时文件，
     * 登记失败时回滚物理文件避免孤儿残留。
     */
    public ChatFileVO upload(MultipartFile upload) {
        requirePlatformEnabled();
        long tenantId = TenantContextUtils.currentTenantId();
        tenantConfigService.requireFileUploadEnabled(tenantId);
        FilePolicyBO policy = tenantConfigService.resolveFilePolicy(tenantId);

        if (upload == null || upload.isEmpty()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "上传文件为空");
        }
        String originalName = originalName(upload.getOriginalFilename());
        String extension = extensionOf(originalName);
        CategoryFilePolicyBO imagePolicy = requireImagePolicy(policy, extension);

        byte[] content;
        try {
            content = upload.getBytes();
        } catch (IOException exception) {
            throw new BusinessException(ApiCode.INTERNAL_ERROR, "文件读取失败");
        }
        long sizeBytes = content.length;
        if (sizeBytes > globalLimits(policy).getMaxFileSizeBytes()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "图片大小超出单文件上限");
        }

        String mimeType = FileMagicNumbers.sniffImageMime(content);
        if (mimeType == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "文件内容不是受支持的图片");
        }
        if (!FileMagicNumbers.extensionMatchesMime(extension, mimeType)) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "图片内容与扩展名不一致");
        }
        ImageDimensions dimensions = ImageDimensions.read(content);
        if (dimensions == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "无法识别图片尺寸");
        }
        requireWithinDimension(imagePolicy, dimensions);

        // 纯内存封装登记信息，物理文件与登记元数据分离
        String fileId = UUIDUtils.uuid();
        String storageKey = tenantId + "/" + fileId;
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put(ChatFileConstants.META_WIDTH, dimensions.getWidth());
        meta.put(ChatFileConstants.META_HEIGHT, dimensions.getHeight());
        meta.put(ChatFileConstants.META_PIXELS, (long) dimensions.getWidth() * dimensions.getHeight());

        ChatFilePO file = new ChatFilePO();
        file.setTenantId(tenantId);
        file.setFileId(fileId);
        file.setUserId(ConfigRules.actor());
        file.setCategory(FileCategory.IMAGE);
        file.setOriginalName(originalName);
        file.setExtension(extension);
        file.setMimeType(mimeType);
        file.setSizeBytes(sizeBytes);
        file.setSha256(sha256(content));
        file.setMetaJson(meta);
        file.setStorageType(fileProperties.getStorageType());
        file.setStorageKey(storageKey);
        file.setStatus(ChatFileStatus.TEMP);
        file.setExpiresAt(Instant.now().plus(Duration.ofHours(fileProperties.getTempTtlHours())));
        file.setRevision(0L);
        file.setCreatorId(file.getUserId());
        file.setCreatorName("");
        file.setLastUpdaterId(file.getUserId());
        file.setLastUpdaterName("");

        try {
            fileStorage.put(storageKey, new ByteArrayInputStream(content));
        } catch (IOException exception) {
            log.error("聊天文件落盘失败，fileId={}", fileId, exception);
            throw new BusinessException(ApiCode.INTERNAL_ERROR, "文件保存失败");
        }
        try {
            chatFileMapper.insert(file);
        } catch (RuntimeException exception) {
            deletePhysicalQuietly(storageKey);
            throw exception;
        }
        log.info("聊天文件上传完成，fileId={}，size={}，mime={}", fileId, sizeBytes, mimeType);
        return ChatFileConverter.toVO(file);
    }

    /**
     * 绑定文件到对话消息
     * <p>
     * 校验文件归属、未过期与总大小后把 TEMP 文件原子更新为 BOUND，并按企业保留天数计算过期时间；
     * 同一交互标识重试时已绑定的文件直接沿用，保证发送重试幂等。
     */
    @Transactional
    public List<ChatFileVO> bindToMessage(long tenantId, long userId, String convId, String sessionId,
                                          String interactionId, List<String> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            return List.of();
        }
        GlobalFileLimitBO limits = globalLimits(tenantConfigService.resolveFilePolicy(tenantId));
        if (fileIds.size() > limits.getMaxFilesPerMessage()) {
            throw new BusinessException(ApiCode.BAD_REQUEST,
                    "单条消息最多携带 " + limits.getMaxFilesPerMessage() + " 个文件");
        }

        List<ChatFilePO> files = chatFileMapper.selectByFileIds(fileIds);
        if (files.size() != fileIds.size()) {
            throw new BusinessException(ApiCode.NOT_FOUND, "部分文件不存在");
        }

        Instant now = Instant.now();
        long totalSizeBytes = 0L;
        List<String> pendingFileIds = new ArrayList<>();
        List<ChatFilePO> boundFiles = new ArrayList<>();
        for (ChatFilePO file : files) {
            if (!Objects.equals(file.getTenantId(), tenantId) || !Objects.equals(file.getUserId(), userId)) {
                throw new BusinessException(ApiCode.NOT_FOUND, "文件不存在");
            }
            if (file.getStatus() == ChatFileStatus.DELETED) {
                throw new BusinessException(ApiCode.NOT_FOUND, "文件不存在");
            }
            if (file.getStatus() == ChatFileStatus.BOUND) {
                if (interactionId.equals(file.getInteractionId())) {
                    boundFiles.add(file);
                    continue;
                }
                throw new BusinessException(ApiCode.CONFLICT, "文件已被其他消息使用");
            }
            if (file.getExpiresAt() != null && !file.getExpiresAt().isAfter(now)) {
                throw new BusinessException(ApiCode.GONE, "文件已过期，请重新上传");
            }
            totalSizeBytes += file.getSizeBytes();
            pendingFileIds.add(file.getFileId());
        }
        if (totalSizeBytes > limits.getMaxTotalSizeBytes()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "文件总大小超出单条消息上限");
        }

        if (!pendingFileIds.isEmpty()) {
            Instant expiresAt = boundExpiresAt(tenantConfigService.resolveFileRetentionDays(tenantId), now);
            int updated = chatFileMapper.bindToMessage(
                    tenantId, userId, convId, sessionId, interactionId, pendingFileIds, expiresAt, userId);
            if (updated != pendingFileIds.size()) {
                throw new BusinessException(ApiCode.CONFLICT, "文件状态已变化，请重试");
            }
            for (ChatFilePO file : files) {
                if (pendingFileIds.contains(file.getFileId())) {
                    file.setConvId(convId);
                    file.setSessionId(sessionId);
                    file.setInteractionId(interactionId);
                    file.setStatus(ChatFileStatus.BOUND);
                    file.setExpiresAt(expiresAt);
                    boundFiles.add(file);
                }
            }
        }
        log.info("聊天文件绑定消息完成，convId={}，interactionId={}，fileCount={}",
                convId, interactionId, boundFiles.size());
        List<ChatFileVO> views = new ArrayList<>();
        for (ChatFilePO file : boundFiles) {
            views.add(ChatFileConverter.toVO(file));
        }
        return views;
    }

    /**
     * 读取文件用于预览
     */
    public ChatFileContentBO loadForPreview(String fileId) {
        return load(fileId);
    }

    /**
     * 读取文件用于下载
     */
    public ChatFileContentBO loadForDownload(String fileId) {
        return load(fileId);
    }

    /**
     * 删除本人上传的临时文件
     * <p>
     * 先删物理文件再软删登记，物理删除失败时保留登记供重试，不产生登记已删文件仍占磁盘的状态。
     */
    public void deleteTempFile(String fileId) {
        ChatFilePO file = requireVisible(fileId);
        long userId = ConfigRules.actor();
        if (!Objects.equals(file.getUserId(), userId)) {
            throw new BusinessException(ApiCode.FORBIDDEN, "只能删除自己上传的文件");
        }
        if (file.getStatus() != ChatFileStatus.TEMP) {
            throw new BusinessException(ApiCode.FORBIDDEN, "仅可删除未绑定对话的临时文件");
        }
        try {
            fileStorage.delete(file.getStorageKey());
        } catch (IOException exception) {
            log.error("聊天文件物理删除失败，fileId={}", fileId, exception);
            throw new BusinessException(ApiCode.INTERNAL_ERROR, "文件删除失败");
        }
        if (chatFileMapper.deleteTempById(fileId, userId) != 1) {
            throw new BusinessException(ApiCode.CONFLICT, "文件状态已变化，无法删除");
        }
        log.info("聊天临时文件已删除，fileId={}", fileId);
    }

    /**
     * 多模态水合读取
     * <p>
     * 供水合中间件在模型调用前拉取已绑定且未过期的文件；文件缺失、过期或读取失败统一返回空，
     * 由中间件降级为文本占位，不让文件故障中断对话。
     */
    public ChatFileReadBO readForHydration(long tenantId, String fileId) {
        ChatFilePO file = chatFileMapper.selectByFileId(fileId);
        if (file == null || file.getStatus() == ChatFileStatus.DELETED
                || !Objects.equals(file.getTenantId(), tenantId)) {
            log.warn("水合读取文件不存在或归属不符，fileId={}，tenantId={}", fileId, tenantId);
            return null;
        }
        if (file.getStatus() != ChatFileStatus.BOUND) {
            log.warn("水合读取未绑定文件，fileId={}", fileId);
            return null;
        }
        if (file.getExpiresAt() != null && !file.getExpiresAt().isAfter(Instant.now())) {
            log.warn("水合读取文件已过期，fileId={}", fileId);
            return null;
        }
        try (InputStream stream = fileStorage.openStream(file.getStorageKey())) {
            return new ChatFileReadBO(file.getOriginalName(), file.getMimeType(), stream.readAllBytes());
        } catch (IOException exception) {
            log.error("水合读取文件失败，fileId={}", fileId, exception);
            return null;
        }
    }

    /**
     * 清理过期文件
     * <p>
     * 物理删除成功后再软删登记，物理删除失败的下轮重试；返回本轮软删数量。
     */
    public int cleanupExpired() {
        Instant now = Instant.now();
        int cleaned = 0;
        List<ChatFilePO> expired = chatFileMapper.selectExpiredFiles(now, CLEANUP_BATCH_SIZE);
        for (ChatFilePO file : expired) {
            try {
                fileStorage.delete(file.getStorageKey());
            } catch (IOException exception) {
                log.warn("过期文件物理删除失败，fileId={}，msg={}", file.getFileId(), exception.getMessage());
                continue;
            }
            if (chatFileMapper.markDeletedExpired(file.getId()) == 1) {
                cleaned++;
            }
        }
        if (cleaned > 0) {
            log.info("过期聊天文件清理完成，count={}", cleaned);
        }
        return cleaned;
    }

    private ChatFileContentBO load(String fileId) {
        ChatFilePO file = requireVisible(fileId);
        if (file.getExpiresAt() != null && !file.getExpiresAt().isAfter(Instant.now())) {
            throw new BusinessException(ApiCode.GONE, "文件已过期");
        }
        try {
            return new ChatFileContentBO(file, fileStorage.openStream(file.getStorageKey()));
        } catch (IOException exception) {
            log.error("聊天文件内容读取失败，fileId={}", fileId, exception);
            throw new BusinessException(ApiCode.INTERNAL_ERROR, "文件内容不可用");
        }
    }

    private ChatFilePO requireVisible(String fileId) {
        ChatFilePO file = chatFileMapper.selectByFileId(fileId);
        if (file == null || file.getStatus() == ChatFileStatus.DELETED) {
            throw new BusinessException(ApiCode.NOT_FOUND, "文件不存在");
        }
        TenantContextUtils.assertReadable(file.getTenantId());
        return file;
    }

    private void requirePlatformEnabled() {
        if (!fileProperties.isEnabled()) {
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "文件上传服务未启用");
        }
        if (!"LOCAL".equalsIgnoreCase(fileProperties.getStorageType())) {
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "当前仅支持本地文件存储");
        }
    }

    private CategoryFilePolicyBO requireImagePolicy(FilePolicyBO policy, String extension) {
        CategoryFilePolicyBO imagePolicy = policy.getCategories() == null
                ? null : policy.getCategories().get(FileCategory.IMAGE);
        if (imagePolicy == null || imagePolicy.getExtensions() == null
                || !imagePolicy.getExtensions().contains(extension)) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "不支持的图片格式：" + extension);
        }
        return imagePolicy;
    }

    private void requireWithinDimension(CategoryFilePolicyBO imagePolicy, ImageDimensions dimensions) {
        if (imagePolicy.getMaxWidth() != null && dimensions.getWidth() > imagePolicy.getMaxWidth()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "图片宽度超出企业上限");
        }
        if (imagePolicy.getMaxHeight() != null && dimensions.getHeight() > imagePolicy.getMaxHeight()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "图片高度超出企业上限");
        }
        long pixels = (long) dimensions.getWidth() * dimensions.getHeight();
        if (imagePolicy.getMaxPixels() != null && pixels > imagePolicy.getMaxPixels()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "图片总像素超出企业上限");
        }
    }

    private GlobalFileLimitBO globalLimits(FilePolicyBO policy) {
        return policy != null && policy.getGlobal() != null ? policy.getGlobal() : GlobalFileLimitBO.defaults();
    }

    private Instant boundExpiresAt(Integer retentionDays, Instant now) {
        return retentionDays != null && retentionDays > 0 ? now.plus(Duration.ofDays(retentionDays)) : null;
    }

    private String originalName(String submittedName) {
        if (submittedName == null || submittedName.isBlank()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "缺少原始文件名");
        }
        return submittedName.trim();
    }

    private String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(content));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 不可用", impossible);
        }
    }

    private void deletePhysicalQuietly(String storageKey) {
        try {
            fileStorage.delete(storageKey);
        } catch (IOException ignored) {
            log.warn("登记失败后的物理文件回收失败，storageKey={}", storageKey);
        }
    }
}
