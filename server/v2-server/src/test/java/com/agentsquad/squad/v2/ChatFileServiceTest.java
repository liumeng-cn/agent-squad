package com.agentsquad.squad.v2;

import com.agentsquad.squad.common.bo.CurrentUserBO;
import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.common.utils.IdentityAssertion;
import com.agentsquad.squad.v2.bo.ChatFileContentBO;
import com.agentsquad.squad.v2.bo.FilePolicyBO;
import com.agentsquad.squad.v2.config.properties.ChatFileProperties;
import com.agentsquad.squad.v2.enums.ChatFileStatus;
import com.agentsquad.squad.v2.enums.FileCategory;
import com.agentsquad.squad.v2.file.ChatFileConstants;
import com.agentsquad.squad.v2.file.FileStorageAdapter;
import com.agentsquad.squad.v2.mapper.ChatFileMapper;
import com.agentsquad.squad.v2.po.ChatFilePO;
import com.agentsquad.squad.v2.service.ChatFileService;
import com.agentsquad.squad.v2.service.TenantConfigService;
import com.agentsquad.squad.v2.utils.FileMagicNumbers;
import com.agentsquad.squad.v2.vo.ChatFileVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 聊天文件服务单元测试
 * <p>
 * 覆盖上传登记与魔数校验、绑定对话的幂等与冲突、预览下载的可见性与过期拒绝、临时文件删除。
 */
class ChatFileServiceTest {
    private static final long TENANT_ID = 100001L;

    private static final long USER_ID = 1L;

    private ChatFileMapper chatFileMapper;

    private FileStorageAdapter fileStorage;

    private TenantConfigService tenantConfigService;

    private ChatFileProperties fileProperties;

    private ChatFileService service;

    @BeforeEach
    void setUpRequestContext() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        CurrentUserBO user = new CurrentUserBO();
        user.setUserId(String.valueOf(USER_ID));
        user.setTenantId(String.valueOf(TENANT_ID));
        request.setAttribute(IdentityAssertion.ATTRIBUTE, user);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        chatFileMapper = mock(ChatFileMapper.class);
        fileStorage = mock(FileStorageAdapter.class);
        tenantConfigService = mock(TenantConfigService.class);
        fileProperties = new ChatFileProperties();
        fileProperties.setEnabled(true);
        fileProperties.setStorageType("LOCAL");
        fileProperties.setLocalBaseDir("/tmp/agent-squad-test-files");
        fileProperties.setTempTtlHours(24);

        service = new ChatFileService();
        ReflectionTestUtils.setField(service, "fileProperties", fileProperties);
        ReflectionTestUtils.setField(service, "fileStorage", fileStorage);
        ReflectionTestUtils.setField(service, "chatFileMapper", chatFileMapper);
        ReflectionTestUtils.setField(service, "tenantConfigService", tenantConfigService);
    }

    @AfterEach
    void tearDownRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void uploadRegistersTempFileAndStoresBytes() throws Exception {
        when(tenantConfigService.resolveFilePolicy(TENANT_ID)).thenReturn(FilePolicyBO.defaults());
        byte[] png = png(16, 16);

        ChatFileVO view = service.upload(uploadOf("test.png", png));

        ArgumentCaptor<ChatFilePO> captured = ArgumentCaptor.forClass(ChatFilePO.class);
        verify(chatFileMapper).insert(captured.capture());
        ChatFilePO file = captured.getValue();
        assertThat(file.getStatus()).isEqualTo(ChatFileStatus.TEMP);
        assertThat(file.getFileId()).isNotBlank();
        assertThat(file.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(file.getUserId()).isEqualTo(USER_ID);
        assertThat(file.getMimeType()).isEqualTo(FileMagicNumbers.MIME_PNG);
        assertThat(file.getStorageKey()).isEqualTo(TENANT_ID + "/" + file.getFileId());
        assertThat(file.getExpiresAt()).isNotNull();
        assertThat(file.getMetaJson().get(ChatFileConstants.META_WIDTH)).isEqualTo(16);
        assertThat(file.getMetaJson().get(ChatFileConstants.META_HEIGHT)).isEqualTo(16);
        verify(fileStorage).put(eq(file.getStorageKey()), any(InputStream.class));
        verify(tenantConfigService).requireFileUploadEnabled(TENANT_ID);
        assertThat(view.getFileId()).isEqualTo(file.getFileId());
        assertThat(view.getStatus()).isEqualTo("TEMP");
        assertThat(view.getPreviewUrl()).endsWith("/preview");
        assertThat(view.getDownloadUrl()).endsWith("/download");
    }

    @Test
    void uploadRejectedWhenPlatformDisabled() {
        fileProperties.setEnabled(false);

        assertThatThrownBy(() -> service.upload(mock(MultipartFile.class)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.SERVICE_UNAVAILABLE);
        verify(chatFileMapper, never()).insert(any(ChatFilePO.class));
    }

    @Test
    void uploadRejectsNonImageBytes() throws Exception {
        when(tenantConfigService.resolveFilePolicy(TENANT_ID)).thenReturn(FilePolicyBO.defaults());
        MultipartFile upload = uploadOf("fake.png", "hello world".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> service.upload(upload))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.BAD_REQUEST)
                .hasMessageContaining("不是受支持的图片");
        verify(chatFileMapper, never()).insert(any(ChatFilePO.class));
    }

    @Test
    void uploadRejectsExtensionMismatch() throws Exception {
        when(tenantConfigService.resolveFilePolicy(TENANT_ID)).thenReturn(FilePolicyBO.defaults());
        MultipartFile upload = uploadOf("fake.jpg", png(16, 16));

        assertThatThrownBy(() -> service.upload(upload))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.BAD_REQUEST)
                .hasMessageContaining("扩展名不一致");
    }

    @Test
    void bindToMessageUpdatesTempFilesAndReturnsBoundViews() {
        ChatFilePO file = tempFile("f1");
        when(tenantConfigService.resolveFilePolicy(TENANT_ID)).thenReturn(FilePolicyBO.defaults());
        when(tenantConfigService.resolveFileRetentionDays(TENANT_ID)).thenReturn(90);
        when(chatFileMapper.selectByFileIds(List.of("f1"))).thenReturn(List.of(file));
        when(chatFileMapper.bindToMessage(eq(TENANT_ID), eq(USER_ID), eq("c1"), eq("s1"), eq("i1"),
                eq(List.of("f1")), any(Instant.class), eq(USER_ID))).thenReturn(1);

        List<ChatFileVO> views = service.bindToMessage(TENANT_ID, USER_ID, "c1", "s1", "i1", List.of("f1"));

        assertThat(views).hasSize(1);
        assertThat(views.get(0).getFileId()).isEqualTo("f1");
        assertThat(views.get(0).getStatus()).isEqualTo("BOUND");
    }

    @Test
    void bindToMessageSkipsAlreadyBoundFilesForSameInteraction() {
        ChatFilePO file = tempFile("f1");
        file.setStatus(ChatFileStatus.BOUND);
        file.setInteractionId("i1");
        when(tenantConfigService.resolveFilePolicy(TENANT_ID)).thenReturn(FilePolicyBO.defaults());
        when(chatFileMapper.selectByFileIds(List.of("f1"))).thenReturn(List.of(file));

        List<ChatFileVO> views = service.bindToMessage(TENANT_ID, USER_ID, "c1", "s1", "i1", List.of("f1"));

        assertThat(views).hasSize(1);
        verify(chatFileMapper, never()).bindToMessage(anyLong(), anyLong(), anyString(), anyString(),
                anyString(), anyList(), any(Instant.class), anyLong());
    }

    @Test
    void bindToMessageRejectsFileBoundToOtherInteraction() {
        ChatFilePO file = tempFile("f1");
        file.setStatus(ChatFileStatus.BOUND);
        file.setInteractionId("other");
        when(tenantConfigService.resolveFilePolicy(TENANT_ID)).thenReturn(FilePolicyBO.defaults());
        when(chatFileMapper.selectByFileIds(List.of("f1"))).thenReturn(List.of(file));

        assertThatThrownBy(() -> service.bindToMessage(TENANT_ID, USER_ID, "c1", "s1", "i1", List.of("f1")))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.CONFLICT);
    }

    @Test
    void bindToMessageKeepsFilesForeverWhenRetentionZero() {
        ChatFilePO file = tempFile("f1");
        when(tenantConfigService.resolveFilePolicy(TENANT_ID)).thenReturn(FilePolicyBO.defaults());
        when(tenantConfigService.resolveFileRetentionDays(TENANT_ID)).thenReturn(0);
        when(chatFileMapper.selectByFileIds(List.of("f1"))).thenReturn(List.of(file));
        when(chatFileMapper.bindToMessage(eq(TENANT_ID), eq(USER_ID), eq("c1"), eq("s1"), eq("i1"),
                eq(List.of("f1")), org.mockito.ArgumentMatchers.isNull(), eq(USER_ID))).thenReturn(1);

        service.bindToMessage(TENANT_ID, USER_ID, "c1", "s1", "i1", List.of("f1"));

        ArgumentCaptor<Instant> expiresCaptor = ArgumentCaptor.forClass(Instant.class);
        verify(chatFileMapper).bindToMessage(eq(TENANT_ID), eq(USER_ID), eq("c1"), eq("s1"), eq("i1"),
                eq(List.of("f1")), expiresCaptor.capture(), eq(USER_ID));
        assertThat(expiresCaptor.getValue()).isNull();
    }

    @Test
    void loadForPreviewReturnsStreamForVisibleFile() throws Exception {
        ChatFilePO file = tempFile("f1");
        file.setStatus(ChatFileStatus.BOUND);
        file.setExpiresAt(null);
        when(chatFileMapper.selectByFileId("f1")).thenReturn(file);
        when(fileStorage.openStream(file.getStorageKey()))
                .thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));

        ChatFileContentBO content = service.loadForPreview("f1");

        assertThat(content.getFile().getFileId()).isEqualTo("f1");
        assertThat(content.getStream().readAllBytes()).containsExactly(1, 2, 3);
    }

    @Test
    void loadForPreviewRejectsExpiredFile() {
        ChatFilePO file = tempFile("f1");
        file.setExpiresAt(Instant.now().minus(Duration.ofHours(1)));
        when(chatFileMapper.selectByFileId("f1")).thenReturn(file);

        assertThatThrownBy(() -> service.loadForPreview("f1"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.GONE);
    }

    @Test
    void deleteTempFileRemovesPhysicalFileThenMarksDeleted() throws Exception {
        ChatFilePO file = tempFile("f1");
        when(chatFileMapper.selectByFileId("f1")).thenReturn(file);
        when(chatFileMapper.deleteTempById("f1", USER_ID)).thenReturn(1);

        service.deleteTempFile("f1");

        verify(fileStorage).delete(file.getStorageKey());
        verify(chatFileMapper).deleteTempById("f1", USER_ID);
    }

    @Test
    void deleteTempFileRejectsBoundFile() throws Exception {
        ChatFilePO file = tempFile("f1");
        file.setStatus(ChatFileStatus.BOUND);
        when(chatFileMapper.selectByFileId("f1")).thenReturn(file);

        assertThatThrownBy(() -> service.deleteTempFile("f1"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.FORBIDDEN);
        verify(fileStorage, never()).delete(anyString());
    }

    private static ChatFilePO tempFile(String fileId) {
        ChatFilePO file = new ChatFilePO();
        file.setTenantId(TENANT_ID);
        file.setUserId(USER_ID);
        file.setFileId(fileId);
        file.setCategory(FileCategory.IMAGE);
        file.setMimeType(FileMagicNumbers.MIME_PNG);
        file.setOriginalName(fileId + ".png");
        file.setSizeBytes(100L);
        file.setStorageKey(TENANT_ID + "/" + fileId);
        file.setStatus(ChatFileStatus.TEMP);
        file.setExpiresAt(Instant.now().plus(Duration.ofHours(1)));
        return file;
    }

    private static MultipartFile uploadOf(String name, byte[] content) throws Exception {
        MultipartFile upload = mock(MultipartFile.class);
        when(upload.isEmpty()).thenReturn(false);
        when(upload.getOriginalFilename()).thenReturn(name);
        when(upload.getBytes()).thenReturn(content);
        return upload;
    }

    private static byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
}
