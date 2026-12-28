package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.config.properties.KnowledgeIndexProperties;
import com.agentsquad.squad.v2.enums.KnowledgeSourceAuthMode;
import com.agentsquad.squad.v2.enums.KnowledgeSourceItemStatus;
import com.agentsquad.squad.v2.enums.KnowledgeSourceScopeType;
import com.agentsquad.squad.v2.enums.KnowledgeSourceStatus;
import com.agentsquad.squad.v2.enums.KnowledgeSourceTaskStage;
import com.agentsquad.squad.v2.enums.KnowledgeSourceTaskStatus;
import com.agentsquad.squad.v2.enums.KnowledgeSourceTaskType;
import com.agentsquad.squad.v2.enums.KnowledgeSourceType;
import com.agentsquad.squad.v2.mapper.KnowledgeDocMapper;
import com.agentsquad.squad.v2.mapper.KnowledgeDocVersionMapper;
import com.agentsquad.squad.v2.mapper.KnowledgeIndexTaskMapper;
import com.agentsquad.squad.v2.mapper.KnowledgeSourceItemMapper;
import com.agentsquad.squad.v2.mapper.KnowledgeSourceMapper;
import com.agentsquad.squad.v2.mapper.KnowledgeSourceTaskMapper;
import com.agentsquad.squad.v2.model.bo.FeishuBlockPageBO;
import com.agentsquad.squad.v2.model.bo.FeishuNodeBO;
import com.agentsquad.squad.v2.model.bo.FeishuNodePageBO;
import com.agentsquad.squad.v2.model.bo.SourceCursorBO;
import com.agentsquad.squad.v2.model.po.KnowledgeIndexTaskPO;
import com.agentsquad.squad.v2.model.po.KnowledgeSourceItemPO;
import com.agentsquad.squad.v2.model.po.KnowledgeSourcePO;
import com.agentsquad.squad.v2.model.po.KnowledgeSourceTaskPO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 知识来源任务执行测试
 * <p>
 * 覆盖分页子节点遍历、重复节点去重、部分失败隔离、限深子树与断点游标续跑。
 */
@ExtendWith(MockitoExtension.class)
class KnowledgeSourceTaskServiceTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private KnowledgeService knowledgeService;

    @Mock
    private FeishuSourceService feishuSourceService;

    @Mock
    private FeishuApiClient feishuApiClient;

    @Mock
    private KnowledgeSourceMapper knowledgeSourceMapper;

    @Mock
    private KnowledgeSourceTaskMapper knowledgeSourceTaskMapper;

    @Mock
    private KnowledgeSourceItemMapper knowledgeSourceItemMapper;

    @Mock
    private KnowledgeDocMapper knowledgeDocMapper;

    @Mock
    private KnowledgeDocVersionMapper knowledgeDocVersionMapper;

    @Mock
    private KnowledgeIndexTaskMapper knowledgeIndexTaskMapper;

    @Mock
    private Executor knowledgeIndexExecutor;

    @Mock
    private TransactionTemplate transactionTemplate;

    private KnowledgeSourceTaskService service;

    @BeforeEach
    void setUp() {
        service = new KnowledgeSourceTaskService();
        ReflectionTestUtils.setField(service, "knowledgeIndexProperties", new KnowledgeIndexProperties());
        ReflectionTestUtils.setField(service, "knowledgeService", knowledgeService);
        ReflectionTestUtils.setField(service, "feishuSourceService", feishuSourceService);
        ReflectionTestUtils.setField(service, "feishuApiClient", feishuApiClient);
        ReflectionTestUtils.setField(service, "knowledgeSourceMapper", knowledgeSourceMapper);
        ReflectionTestUtils.setField(service, "knowledgeSourceTaskMapper", knowledgeSourceTaskMapper);
        ReflectionTestUtils.setField(service, "knowledgeSourceItemMapper", knowledgeSourceItemMapper);
        ReflectionTestUtils.setField(service, "knowledgeDocMapper", knowledgeDocMapper);
        ReflectionTestUtils.setField(service, "knowledgeDocVersionMapper", knowledgeDocVersionMapper);
        ReflectionTestUtils.setField(service, "knowledgeIndexTaskMapper", knowledgeIndexTaskMapper);
        ReflectionTestUtils.setField(service, "knowledgeIndexExecutor", knowledgeIndexExecutor);
        ReflectionTestUtils.setField(service, "transactionTemplate", transactionTemplate);
    }

    @Test
    void executeSubtreeTaskPaginatesDeduplicatesAndSucceeds() throws Exception {
        KnowledgeSourcePO source = sampleSource(KnowledgeSourceScopeType.SUBTREE, 3);
        KnowledgeSourceTaskPO task = sampleTask(source, KnowledgeSourceTaskType.DISCOVER, new SourceCursorBO());
        List<KnowledgeSourceItemPO> ledger = new ArrayList<>();

        when(knowledgeSourceMapper.selectActiveById(source.getSourceId(), null)).thenReturn(source);
        when(feishuApiClient.resolveAccessToken(source.getTenantId(), KnowledgeSourceAuthMode.BOT, ""))
                .thenReturn("tenant-token");
        when(knowledgeSourceTaskMapper.updateProgress(any())).thenReturn(1);
        when(knowledgeSourceItemMapper.selectBySourceAndObjectId(eq(source.getSourceId()), anyString()))
                .thenAnswer(invocation -> findInLedger(ledger, invocation.getArgument(1)));
        when(knowledgeSourceItemMapper.upsertItem(any())).thenAnswer(invocation -> {
            upsertLedger(ledger, invocation.getArgument(0));
            return 1;
        });
        when(knowledgeSourceItemMapper.selectBySource(source.getSourceId())).thenReturn(ledger);

        FeishuNodePageBO page1 = new FeishuNodePageBO();
        page1.setItems(List.of(childNode("space-1", "node-c1", "doc-c1", "子页一", false)));
        page1.setHasMore(true);
        page1.setPageToken("cursor-page-2");

        FeishuNodePageBO page2 = new FeishuNodePageBO();
        page2.setItems(List.of(
                childNode("space-1", "node-c1", "doc-c1", "重复子页一", false),
                childNode("space-1", "node-c2", "doc-c2", "子页二", false)
        ));
        page2.setHasMore(false);

        when(feishuApiClient.listWikiChildNodes(100001L, "space-1", "node-root", "", 50, "tenant-token"))
                .thenReturn(page1);
        when(feishuApiClient.listWikiChildNodes(100001L, "space-1", "node-root", "cursor-page-2", 50, "tenant-token"))
                .thenReturn(page2);
        when(feishuApiClient.listDocxBlocks(eq(100001L), anyString(), eq(""), eq(500), eq("tenant-token")))
                .thenReturn(sampleBlocks("飞书文档正文内容"));

        service.executeTask(task, 1L);

        ArgumentCaptor<KnowledgeSourceTaskPO> finishCaptor = ArgumentCaptor.forClass(KnowledgeSourceTaskPO.class);
        verify(knowledgeSourceTaskMapper).finishTask(finishCaptor.capture());
        KnowledgeSourceTaskPO finished = finishCaptor.getValue();
        assertEquals(KnowledgeSourceTaskStatus.SUCCESS, finished.getStatus());
        assertEquals(3, finished.getTotalCount());
        assertEquals(3, finished.getSuccessCount());
        assertEquals(0, finished.getFailedCount());
        assertEquals(3, ledger.size());
        verify(knowledgeIndexTaskMapper, atLeastOnce()).insert(any(KnowledgeIndexTaskPO.class));
    }

    @Test
    void executeSubtreeTaskMarksPartialSuccessWhenOneChildForbidden() throws Exception {
        KnowledgeSourcePO source = sampleSource(KnowledgeSourceScopeType.SUBTREE, 2);
        KnowledgeSourceTaskPO task = sampleTask(source, KnowledgeSourceTaskType.DISCOVER, new SourceCursorBO());
        List<KnowledgeSourceItemPO> ledger = new ArrayList<>();

        when(knowledgeSourceMapper.selectActiveById(source.getSourceId(), null)).thenReturn(source);
        when(feishuApiClient.resolveAccessToken(source.getTenantId(), KnowledgeSourceAuthMode.BOT, ""))
                .thenReturn("tenant-token");
        when(knowledgeSourceTaskMapper.updateProgress(any())).thenReturn(1);
        when(knowledgeSourceItemMapper.selectBySourceAndObjectId(eq(source.getSourceId()), anyString()))
                .thenAnswer(invocation -> findInLedger(ledger, invocation.getArgument(1)));
        when(knowledgeSourceItemMapper.upsertItem(any())).thenAnswer(invocation -> {
            upsertLedger(ledger, invocation.getArgument(0));
            return 1;
        });
        when(knowledgeSourceItemMapper.selectBySource(source.getSourceId())).thenReturn(ledger);

        FeishuNodePageBO page = new FeishuNodePageBO();
        page.setItems(List.of(childNode("space-1", "node-denied", "doc-denied", "受限子页", false)));
        page.setHasMore(false);
        when(feishuApiClient.listWikiChildNodes(100001L, "space-1", "node-root", "", 50, "tenant-token"))
                .thenReturn(page);
        when(feishuApiClient.listDocxBlocks(100001L, "doc-root", "", 500, "tenant-token"))
                .thenReturn(sampleBlocks("根页面正文"));
        when(feishuApiClient.listDocxBlocks(100001L, "doc-denied", "", 500, "tenant-token"))
                .thenThrow(new BusinessException(ApiCode.FORBIDDEN, "无权访问该子页面"));

        service.executeTask(task, 1L);

        ArgumentCaptor<KnowledgeSourceTaskPO> finishCaptor = ArgumentCaptor.forClass(KnowledgeSourceTaskPO.class);
        verify(knowledgeSourceTaskMapper).finishTask(finishCaptor.capture());
        KnowledgeSourceTaskPO finished = finishCaptor.getValue();
        assertEquals(KnowledgeSourceTaskStatus.PARTIAL_SUCCESS, finished.getStatus());
        assertEquals(2, finished.getTotalCount());
        assertEquals(1, finished.getSuccessCount());
        assertEquals(1, finished.getFailedCount());

        ArgumentCaptor<KnowledgeSourceItemPO> itemCaptor = ArgumentCaptor.forClass(KnowledgeSourceItemPO.class);
        verify(knowledgeSourceItemMapper, atLeastOnce()).updateProcessResult(itemCaptor.capture());
        assertTrue(itemCaptor.getAllValues().stream()
                .anyMatch(item -> item.getLocalStatus() == KnowledgeSourceItemStatus.ACCESS_LOST));
    }

    @Test
    void executeTaskResumesFromSavedCursorAndSkipsProcessedItems() throws Exception {
        KnowledgeSourcePO source = sampleSource(KnowledgeSourceScopeType.SUBTREE, 2);
        SourceCursorBO cursor = new SourceCursorBO();
        cursor.setDiscoverFinished(true);
        cursor.getProcessedObjectIds().add("doc-done");
        KnowledgeSourceTaskPO task = sampleTask(source, KnowledgeSourceTaskType.DISCOVER, cursor);
        task.setTotalCount(2);
        task.setSuccessCount(1);

        KnowledgeSourceItemPO doneItem = itemOf(source, 1001L, "doc-done", "已完成页面");
        KnowledgeSourceItemPO remainItem = itemOf(source, 1002L, "doc-remain", "待恢复页面");

        when(knowledgeSourceMapper.selectActiveById(source.getSourceId(), null)).thenReturn(source);
        when(feishuApiClient.resolveAccessToken(source.getTenantId(), KnowledgeSourceAuthMode.BOT, ""))
                .thenReturn("tenant-token");
        when(knowledgeSourceTaskMapper.updateProgress(any())).thenReturn(1);
        when(knowledgeSourceItemMapper.selectBySource(source.getSourceId()))
                .thenReturn(List.of(doneItem, remainItem));
        when(feishuApiClient.listDocxBlocks(100001L, "doc-remain", "", 500, "tenant-token"))
                .thenReturn(sampleBlocks("断点续跑后的正文"));

        service.executeTask(task, 2L);

        verify(feishuApiClient, never())
                .listWikiChildNodes(anyLong(), anyString(), anyString(), anyString(), anyInt(), anyString());
        verify(feishuApiClient, never())
                .listDocxBlocks(anyLong(), eq("doc-done"), anyString(), anyInt(), anyString());
        verify(feishuApiClient).listDocxBlocks(100001L, "doc-remain", "", 500, "tenant-token");

        ArgumentCaptor<KnowledgeSourceTaskPO> finishCaptor = ArgumentCaptor.forClass(KnowledgeSourceTaskPO.class);
        verify(knowledgeSourceTaskMapper).finishTask(finishCaptor.capture());
        assertEquals(KnowledgeSourceTaskStatus.SUCCESS, finishCaptor.getValue().getStatus());
        assertEquals(2, finishCaptor.getValue().getSuccessCount());
    }

    private KnowledgeSourcePO sampleSource(KnowledgeSourceScopeType scopeType, int maxDepth) {
        KnowledgeSourcePO source = new KnowledgeSourcePO();
        source.setTenantId(100001L);
        source.setSourceId(90001L);
        source.setKnowledgeId(80001L);
        source.setSourceType(KnowledgeSourceType.FEISHU_WIKI);
        source.setSourceName("研发规范根页面");
        source.setScopeType(scopeType);
        source.setAuthMode(KnowledgeSourceAuthMode.BOT);
        source.setStatus(KnowledgeSourceStatus.ENABLED);
        source.setCreatorId(1001L);
        Map<String, Object> locator = new LinkedHashMap<>();
        locator.put("spaceId", "space-1");
        locator.put("nodeToken", "node-root");
        locator.put("objToken", "doc-root");
        locator.put("objType", "docx");
        locator.put("sourceUrl", "https://example.feishu.cn/wiki/node-root");
        source.setRootLocator(locator);
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("maxDepth", maxDepth);
        config.put("autoPublish", true);
        source.setConfigJson(config);
        return source;
    }

    private KnowledgeSourceTaskPO sampleTask(KnowledgeSourcePO source, KnowledgeSourceTaskType taskType,
                                             SourceCursorBO cursor) {
        KnowledgeSourceTaskPO task = new KnowledgeSourceTaskPO();
        task.setTenantId(source.getTenantId());
        task.setTaskId(91001L);
        task.setSourceId(source.getSourceId());
        task.setTaskType(taskType);
        task.setStatus(KnowledgeSourceTaskStatus.RUNNING);
        task.setStage(KnowledgeSourceTaskStage.DISCOVER);
        task.setTotalCount(0);
        task.setSuccessCount(0);
        task.setFailedCount(0);
        task.setCursorJson(cursor.toMap());
        task.setRevision(1L);
        return task;
    }

    private FeishuNodeBO childNode(String spaceId, String nodeToken, String objToken, String title, boolean hasChild) {
        FeishuNodeBO node = new FeishuNodeBO();
        node.setSpaceId(spaceId);
        node.setNodeToken(nodeToken);
        node.setObjToken(objToken);
        node.setObjType("docx");
        node.setTitle(title);
        node.setHasChild(hasChild);
        return node;
    }

    private FeishuBlockPageBO sampleBlocks(String text) throws Exception {
        FeishuBlockPageBO page = new FeishuBlockPageBO();
        page.setBlocks(List.of(objectMapper.readTree(
                "{\"text\":{\"elements\":[{\"text_run\":{\"content\":\"" + text + "\"}}]}}")));
        page.setHasMore(false);
        return page;
    }

    private KnowledgeSourceItemPO itemOf(KnowledgeSourcePO source, long itemId, String objId, String title) {
        KnowledgeSourceItemPO item = new KnowledgeSourceItemPO();
        item.setTenantId(source.getTenantId());
        item.setItemId(itemId);
        item.setSourceId(source.getSourceId());
        item.setKnowledgeId(source.getKnowledgeId());
        item.setSourceObjectId(objId);
        item.setSourceObjectType("docx");
        item.setTitle(title);
        item.setLocalStatus(KnowledgeSourceItemStatus.DISCOVERED);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("objToken", objId);
        item.setMetadataJson(metadata);
        return item;
    }

    private KnowledgeSourceItemPO findInLedger(List<KnowledgeSourceItemPO> ledger, String objectId) {
        for (KnowledgeSourceItemPO item : ledger) {
            if (objectId.equals(item.getSourceObjectId())) {
                return item;
            }
        }
        return null;
    }

    private void upsertLedger(List<KnowledgeSourceItemPO> ledger, KnowledgeSourceItemPO incoming) {
        for (int index = 0; index < ledger.size(); index++) {
            if (incoming.getSourceObjectId().equals(ledger.get(index).getSourceObjectId())) {
                ledger.set(index, incoming);
                return;
            }
        }
        ledger.add(incoming);
    }
}
