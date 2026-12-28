package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.config.properties.KnowledgeIndexProperties;
import com.agentsquad.squad.v2.converter.KnowledgeSourceConverter;
import com.agentsquad.squad.v2.enums.KnowledgeDocType;
import com.agentsquad.squad.v2.enums.KnowledgeIndexStage;
import com.agentsquad.squad.v2.enums.KnowledgeIndexStatus;
import com.agentsquad.squad.v2.enums.KnowledgeIndexTaskStatus;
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
import com.agentsquad.squad.v2.model.bo.KnowledgeAiEnrichResultBO;
import com.agentsquad.squad.v2.model.bo.SourceCursorBO;
import com.agentsquad.squad.v2.model.dto.KnowledgeSourceCreateDTO;
import com.agentsquad.squad.v2.model.dto.KnowledgeSourceResolveDTO;
import com.agentsquad.squad.v2.model.dto.KnowledgeSourceRetryDTO;
import com.agentsquad.squad.v2.model.po.KnowledgeDocPO;
import com.agentsquad.squad.v2.model.po.KnowledgeDocVersionPO;
import com.agentsquad.squad.v2.model.po.KnowledgeIndexTaskPO;
import com.agentsquad.squad.v2.model.po.KnowledgeSourceItemPO;
import com.agentsquad.squad.v2.model.po.KnowledgeSourcePO;
import com.agentsquad.squad.v2.model.po.KnowledgeSourceTaskPO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceItemVO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceResolveVO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceTaskDetailVO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceTaskVO;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.utils.FeishuBlockParser;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 知识来源任务服务
 * <p>
 * 负责外部知识来源的创建、同步预检、异步分页遍历、文档入库串联与失败项重试；
 * 所有任务状态迁移使用带修订号的条件更新，不依赖数据库悲观锁。
 */
@Slf4j
@Service
public class KnowledgeSourceTaskService {
    private static final int NODE_PAGE_SIZE = 50;
    private static final int BLOCK_PAGE_SIZE = 500;

    @Resource
    private KnowledgeIndexProperties knowledgeIndexProperties;

    @Resource
    private KnowledgeService knowledgeService;

    @Resource
    private FeishuSourceService feishuSourceService;

    @Resource
    private FeishuApiClient feishuApiClient;

    @Resource
    private KnowledgeMediaEnricher knowledgeMediaEnricher;

    @Resource
    private KnowledgeAiEnricher knowledgeAiEnricher;

    @Resource
    private KnowledgeSourceMapper knowledgeSourceMapper;

    @Resource
    private KnowledgeSourceTaskMapper knowledgeSourceTaskMapper;

    @Resource
    private KnowledgeSourceItemMapper knowledgeSourceItemMapper;

    @Resource
    private KnowledgeDocMapper knowledgeDocMapper;

    @Resource
    private KnowledgeDocVersionMapper knowledgeDocVersionMapper;

    @Resource
    private KnowledgeIndexTaskMapper knowledgeIndexTaskMapper;

    @Resource
    private Executor knowledgeIndexExecutor;

    @Resource
    private TransactionTemplate transactionTemplate;

    /**
     * 创建知识来源并提交发现任务
     */
    public KnowledgeSourceTaskVO createAndStart(KnowledgeSourceCreateDTO request) {
        knowledgeService.requireKnowledge(request.getKnowledgeId());
        KnowledgeSourceResolveDTO resolveReq = new KnowledgeSourceResolveDTO();
        resolveReq.setUrl(request.getUrl());
        resolveReq.setAuthMode(request.getAuthMode());
        resolveReq.setScopeType(request.getScopeType());
        resolveReq.setUserAccessToken(request.getUserAccessToken());
        KnowledgeSourceResolveVO resolved = feishuSourceService.resolve(resolveReq);

        KnowledgeSourcePO source = buildSource(request, resolved);
        KnowledgeSourceTaskPO task = buildTask(source, KnowledgeSourceTaskType.DISCOVER,
                KnowledgeSourceTaskStage.CONNECT, new SourceCursorBO());
        transactionTemplate.executeWithoutResult(status -> {
            knowledgeSourceMapper.insert(source);
            knowledgeSourceTaskMapper.insert(task);
        });
        log.info("知识来源任务已创建，sourceId={}，taskId={}，scope={}",
                source.getSourceId(), task.getTaskId(), source.getScopeType());
        return KnowledgeSourceConverter.toTaskVO(task, source);
    }

    /**
     * 查询知识库下的来源任务列表
     */
    public List<KnowledgeSourceTaskVO> listTasksByKnowledge(long knowledgeId) {
        knowledgeService.requireKnowledge(knowledgeId);
        Long tenantId = TenantContextUtils.resolveQueryTenantId(null);
        List<KnowledgeSourcePO> sources = knowledgeSourceMapper.selectByKnowledge(knowledgeId);
        Map<Long, KnowledgeSourcePO> sourceMap = new LinkedHashMap<>();
        for (KnowledgeSourcePO source : sources) {
            sourceMap.put(source.getSourceId(), source);
        }
        List<KnowledgeSourceTaskPO> tasks = knowledgeSourceTaskMapper.selectByKnowledge(knowledgeId, tenantId);
        List<KnowledgeSourceTaskVO> result = new ArrayList<>();
        for (KnowledgeSourceTaskPO task : tasks) {
            result.add(KnowledgeSourceConverter.toTaskVO(task, sourceMap.get(task.getSourceId())));
        }
        return result;
    }

    /**
     * 查询来源任务详情及子对象列表
     */
    public KnowledgeSourceTaskDetailVO getTaskDetail(long taskId) {
        KnowledgeSourceTaskPO task = requireTask(taskId);
        KnowledgeSourcePO source = requireSource(task.getSourceId());
        List<KnowledgeSourceItemPO> items = knowledgeSourceItemMapper.selectBySource(source.getSourceId());
        List<KnowledgeSourceItemVO> itemViews = items.stream()
                .map(KnowledgeSourceConverter::toItemVO)
                .toList();
        KnowledgeSourceTaskDetailVO detail = new KnowledgeSourceTaskDetailVO();
        detail.setTask(KnowledgeSourceConverter.toTaskVO(task, source));
        detail.setSource(KnowledgeSourceConverter.toSourceVO(source));
        detail.setItems(itemViews);
        return detail;
    }

    /**
     * 触发来源增量同步
     */
    public KnowledgeSourceTaskVO triggerSync(long sourceId) {
        KnowledgeSourcePO source = requireSource(sourceId);
        KnowledgeSourceTaskPO latest = knowledgeSourceTaskMapper.selectLatestBySource(sourceId);
        if (latest != null && isUnfinished(latest.getStatus())) {
            return KnowledgeSourceConverter.toTaskVO(latest, source);
        }
        KnowledgeSourceTaskPO task = buildTask(source, KnowledgeSourceTaskType.SYNC,
                KnowledgeSourceTaskStage.CONNECT, new SourceCursorBO());
        knowledgeSourceTaskMapper.insert(task);
        log.info("已触发知识来源增量同步，sourceId={}，taskId={}", sourceId, task.getTaskId());
        return KnowledgeSourceConverter.toTaskVO(task, source);
    }

    /**
     * 重试来源任务中的失败对象
     */
    public KnowledgeSourceTaskVO retryFailed(long taskId, KnowledgeSourceRetryDTO request) {
        KnowledgeSourceTaskPO origin = requireTask(taskId);
        KnowledgeSourcePO source = requireSource(origin.getSourceId());
        List<KnowledgeSourceItemPO> targets = (request != null && request.getItemIds() != null
                && !request.getItemIds().isEmpty())
                ? knowledgeSourceItemMapper.selectByItemIds(source.getSourceId(), request.getItemIds())
                : knowledgeSourceItemMapper.selectFailedBySource(source.getSourceId());
        if (targets.isEmpty()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "当前来源没有可重试的失败对象");
        }
        SourceCursorBO cursor = new SourceCursorBO();
        cursor.setDiscoverFinished(true);
        for (KnowledgeSourceItemPO item : targets) {
            cursor.getRetryItemIds().add(item.getItemId());
        }
        KnowledgeSourceTaskPO retryTask = buildTask(source, KnowledgeSourceTaskType.REPARSE,
                KnowledgeSourceTaskStage.FETCH, cursor);
        retryTask.setTotalCount(targets.size());
        knowledgeSourceTaskMapper.insert(retryTask);
        log.info("已创建来源失败项重试任务，originTaskId={}，retryTaskId={}，count={}",
                taskId, retryTask.getTaskId(), targets.size());
        return KnowledgeSourceConverter.toTaskVO(retryTask, source);
    }

    /**
     * 轮询领取待处理来源任务
     */
    @Scheduled(fixedDelayString = "${agentsquad.v2.knowledge-index.poll-interval-ms:3000}")
    public void pollPendingTasks() {
        if (!knowledgeIndexProperties.isEnabled()) {
            return;
        }
        List<KnowledgeSourceTaskPO> pending = knowledgeSourceTaskMapper
                .selectPending(knowledgeIndexProperties.getPollBatchSize());
        for (KnowledgeSourceTaskPO task : pending) {
            KnowledgeSourceTaskPO claim = new KnowledgeSourceTaskPO();
            claim.setTaskId(task.getTaskId());
            claim.setRevision(task.getRevision());
            claim.setInstanceId(instanceId());
            if (knowledgeSourceTaskMapper.claimTask(claim) == 1) {
                knowledgeIndexExecutor.execute(() -> executeTask(task, task.getRevision() + 1));
            }
        }
    }

    /**
     * 执行单个来源任务，异常统一落库为失败状态
     */
    public void executeTask(KnowledgeSourceTaskPO task, long initialRevision) {
        AtomicLong revision = new AtomicLong(initialRevision);
        SourceCursorBO cursor = SourceCursorBO.fromMap(task.getCursorJson());
        AtomicInteger totalCount = new AtomicInteger(safeInt(task.getTotalCount()));
        AtomicInteger successCount = new AtomicInteger(safeInt(task.getSuccessCount()));
        AtomicInteger failedCount = new AtomicInteger(safeInt(task.getFailedCount()));
        try {
            KnowledgeSourcePO source = knowledgeSourceMapper.selectActiveById(task.getSourceId(), null);
            if (source == null) {
                throw new BusinessException(ApiCode.NOT_FOUND, "来源配置已删除");
            }
            String userToken = configText(source.getConfigJson(), "userAccessToken");
            String accessToken = feishuApiClient.resolveAccessToken(
                    source.getTenantId(), source.getAuthMode(), userToken);

            if (!cursor.isDiscoverFinished() && task.getTaskType() != KnowledgeSourceTaskType.REPARSE) {
                discoverItems(task, source, accessToken, cursor, totalCount, successCount, failedCount, revision);
            }

            List<KnowledgeSourceItemPO> allSourceItems = knowledgeSourceItemMapper.selectBySource(source.getSourceId());
            List<KnowledgeSourceItemPO> items = selectItemsToProcess(source.getSourceId(), cursor, allSourceItems);
            totalCount.set(Math.max(totalCount.get(), items.size()));
            saveProgress(task.getTaskId(), KnowledgeSourceTaskStage.FETCH,
                    totalCount.get(), successCount.get(), failedCount.get(), cursor, revision);

            Map<Long, KnowledgeSourceItemPO> itemById = new LinkedHashMap<>();
            Map<Long, Long> itemDocIdMap = new LinkedHashMap<>();
            Set<Long> parentItemIds = new HashSet<>();
            for (KnowledgeSourceItemPO existing : allSourceItems) {
                itemById.put(existing.getItemId(), existing);
                if (existing.getDocId() != null) {
                    itemDocIdMap.put(existing.getItemId(), existing.getDocId());
                }
                if (existing.getParentItemId() != null) {
                    parentItemIds.add(existing.getParentItemId());
                }
            }

            boolean autoPublish = !Boolean.FALSE.equals(source.getConfigJson().get("autoPublish"));
            boolean aiEnrich = Boolean.TRUE.equals(source.getConfigJson().get("aiEnrich"));
            for (KnowledgeSourceItemPO item : items) {
                if (cursor.getProcessedObjectIds().contains(item.getSourceObjectId())) {
                    continue;
                }
                Long parentDocId = item.getParentItemId() == null ? null : itemDocIdMap.get(item.getParentItemId());
                String breadcrumb = buildBreadcrumb(item, itemById);
                boolean hasChildren = parentItemIds.contains(item.getItemId());
                Long resolvedDocId = processItem(source, item, parentDocId, breadcrumb, hasChildren,
                        accessToken, autoPublish, aiEnrich);
                if (resolvedDocId != null) {
                    itemDocIdMap.put(item.getItemId(), resolvedDocId);
                    successCount.incrementAndGet();
                } else {
                    failedCount.incrementAndGet();
                }
                cursor.getProcessedObjectIds().add(item.getSourceObjectId());
                saveProgress(task.getTaskId(), KnowledgeSourceTaskStage.INDEX,
                        totalCount.get(), successCount.get(), failedCount.get(), cursor, revision);
            }

            KnowledgeSourceTaskStatus finalStatus = resolveFinalStatus(successCount.get(), failedCount.get());
            String summary = failedCount.get() > 0
                    ? "部分对象处理失败，失败数=" + failedCount.get()
                    : "";
            finishTask(task.getTaskId(), finalStatus, KnowledgeSourceTaskStage.DONE,
                    totalCount.get(), successCount.get(), failedCount.get(), cursor, summary, revision);
            log.info("知识来源任务结束，taskId={}，status={}，total={}，success={}，failed={}",
                    task.getTaskId(), finalStatus, totalCount.get(), successCount.get(), failedCount.get());
        } catch (RuntimeException failure) {
            log.warn("知识来源任务执行失败，taskId={}，msg={}", task.getTaskId(), failure.getMessage());
            finishTask(task.getTaskId(), KnowledgeSourceTaskStatus.FAILED, KnowledgeSourceTaskStage.DISCOVER,
                    totalCount.get(), successCount.get(), failedCount.get(), cursor,
                    truncate(failure.getMessage()), revision);
        }
    }

    private void discoverItems(KnowledgeSourceTaskPO task, KnowledgeSourcePO source, String accessToken,
                               SourceCursorBO cursor, AtomicInteger totalCount, AtomicInteger successCount,
                               AtomicInteger failedCount, AtomicLong revision) {
        Map<String, Object> locator = source.getRootLocator();
        String spaceId = SourceCursorBO.stringVal(locator.get("spaceId"));
        String rootNodeToken = SourceCursorBO.stringVal(locator.get("nodeToken"));
        String rootObjToken = SourceCursorBO.stringVal(locator.get("objToken"));
        String rootObjType = SourceCursorBO.stringVal(locator.get("objType"));
        String rootUrl = SourceCursorBO.stringVal(locator.get("sourceUrl"));
        String rootObjectId = rootObjToken.isBlank() ? rootNodeToken : rootObjToken;

        Long rootItemId = ensureRootItem(source, rootObjectId, rootNodeToken, rootObjToken,
                rootObjType, rootUrl, cursor, totalCount);
        if (source.getScopeType() != KnowledgeSourceScopeType.SINGLE && !spaceId.isBlank()) {
            expandSubtree(task, source, spaceId, rootNodeToken, rootItemId, accessToken,
                    cursor, totalCount, successCount, failedCount, revision);
        }
        cursor.setDiscoverFinished(true);
        saveProgress(task.getTaskId(), KnowledgeSourceTaskStage.DISCOVER,
                totalCount.get(), successCount.get(), failedCount.get(), cursor, revision);
    }

    private Long ensureRootItem(KnowledgeSourcePO source, String rootObjectId, String rootNodeToken,
                                String rootObjToken, String rootObjType, String rootUrl,
                                SourceCursorBO cursor, AtomicInteger totalCount) {
        KnowledgeSourceItemPO existing = knowledgeSourceItemMapper
                .selectBySourceAndObjectId(source.getSourceId(), rootObjectId);
        if (existing != null) {
            cursor.getVisitedObjectIds().add(rootObjectId);
            return existing.getItemId();
        }
        FeishuNodeBO root = new FeishuNodeBO();
        root.setSpaceId(SourceCursorBO.stringVal(source.getRootLocator().get("spaceId")));
        root.setNodeToken(rootNodeToken);
        root.setObjToken(rootObjToken);
        root.setObjType(rootObjType.isBlank() ? "docx" : rootObjType);
        root.setTitle(source.getSourceName());
        root.setSourceUrl(rootUrl);
        root.setDepth(0);
        Long itemId = upsertDiscoveredNode(source, root, null);
        cursor.getVisitedObjectIds().add(rootObjectId);
        totalCount.set(Math.max(totalCount.get(), cursor.getVisitedObjectIds().size()));
        return itemId;
    }

    private void expandSubtree(KnowledgeSourceTaskPO task, KnowledgeSourcePO source, String spaceId,
                               String rootNodeToken, Long rootItemId, String accessToken,
                               SourceCursorBO cursor, AtomicInteger totalCount, AtomicInteger successCount,
                               AtomicInteger failedCount, AtomicLong revision) {
        int maxDepth = SourceCursorBO.intVal(source.getConfigJson().get("maxDepth"));
        if (maxDepth <= 0) {
            maxDepth = 2;
        }
        if (cursor.getActiveParentNodeToken().isBlank() && cursor.getPendingParents().isEmpty()) {
            String startToken = source.getScopeType() == KnowledgeSourceScopeType.SPACE ? "" : rootNodeToken;
            Long startItemId = source.getScopeType() == KnowledgeSourceScopeType.SPACE ? null : rootItemId;
            cursor.getPendingParents().add(SourceCursorBO.parentEntry(startToken, startItemId, 0));
        }

        while (!cursor.getActiveParentNodeToken().isBlank() || !cursor.getPendingParents().isEmpty()) {
            if (cursor.getActiveParentNodeToken().isBlank() && cursor.getPageToken().isBlank()) {
                Map<String, Object> next = cursor.getPendingParents().remove(0);
                cursor.setActiveParentNodeToken(SourceCursorBO.stringVal(next.get("nodeToken")));
                cursor.setActiveParentItemId(SourceCursorBO.longVal(next.get("itemId")));
                cursor.setActiveParentDepth(SourceCursorBO.intVal(next.get("depth")));
            }
            FeishuNodePageBO page = feishuApiClient.listWikiChildNodes(
                    source.getTenantId(), spaceId, cursor.getActiveParentNodeToken(),
                    cursor.getPageToken(), NODE_PAGE_SIZE, accessToken);
            int childDepth = cursor.getActiveParentDepth() + 1;
            for (FeishuNodeBO child : page.getItems()) {
                String objectId = child.getObjToken().isBlank() ? child.getNodeToken() : child.getObjToken();
                if (objectId.isBlank() || cursor.getVisitedObjectIds().contains(objectId)) {
                    continue;
                }
                child.setDepth(childDepth);
                Long childItemId = upsertDiscoveredNode(source, child, cursor.getActiveParentItemId());
                cursor.getVisitedObjectIds().add(objectId);
                boolean allowDeeper = source.getScopeType() != KnowledgeSourceScopeType.SUBTREE_DEPTH
                        || childDepth < maxDepth;
                if (child.isHasChild() && allowDeeper && !child.getNodeToken().isBlank()) {
                    cursor.getPendingParents().add(SourceCursorBO.parentEntry(
                            child.getNodeToken(), childItemId, childDepth));
                }
            }
            totalCount.set(Math.max(totalCount.get(), cursor.getVisitedObjectIds().size()));
            if (page.isHasMore() && !page.getPageToken().isBlank()) {
                cursor.setPageToken(page.getPageToken());
            } else {
                cursor.setActiveParentNodeToken("");
                cursor.setActiveParentItemId(null);
                cursor.setActiveParentDepth(0);
                cursor.setPageToken("");
            }
            saveProgress(task.getTaskId(), KnowledgeSourceTaskStage.DISCOVER,
                    totalCount.get(), successCount.get(), failedCount.get(), cursor, revision);
        }
    }

    private Long upsertDiscoveredNode(KnowledgeSourcePO source, FeishuNodeBO node, Long parentItemId) {
        String objectId = node.getObjToken().isBlank() ? node.getNodeToken() : node.getObjToken();
        KnowledgeSourceItemPO existing = knowledgeSourceItemMapper
                .selectBySourceAndObjectId(source.getSourceId(), objectId);
        long itemId = existing != null ? existing.getItemId() : IdWorker.getId();

        KnowledgeSourceItemPO item = new KnowledgeSourceItemPO();
        item.setTenantId(source.getTenantId());
        item.setItemId(itemId);
        item.setSourceId(source.getSourceId());
        item.setKnowledgeId(source.getKnowledgeId());
        item.setDocId(existing != null ? existing.getDocId() : null);
        item.setParentItemId(parentItemId);
        item.setSourceObjectId(objectId);
        item.setSourceObjectType(node.getObjType().isBlank() ? "docx" : node.getObjType());
        item.setSourceUrl(node.getSourceUrl() == null ? "" : node.getSourceUrl());
        item.setTitle(node.getTitle().isBlank() ? objectId : node.getTitle());
        item.setContentType("DOCUMENT");
        item.setSourceRevision("");
        item.setContentFingerprint(existing != null ? existing.getContentFingerprint() : "");
        item.setLocalStatus(existing != null ? existing.getLocalStatus() : KnowledgeSourceItemStatus.DISCOVERED);
        item.setLastError("");
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("spaceId", node.getSpaceId());
        metadata.put("nodeToken", node.getNodeToken());
        metadata.put("objToken", node.getObjToken());
        metadata.put("objType", node.getObjType());
        metadata.put("depth", node.getDepth());
        item.setMetadataJson(metadata);
        knowledgeSourceItemMapper.upsertItem(item);
        return itemId;
    }

    private Long processItem(KnowledgeSourcePO source, KnowledgeSourceItemPO item, Long parentDocId,
                             String breadcrumb, boolean hasChildren, String accessToken,
                             boolean autoPublish, boolean aiEnrich) {
        try {
            String objToken = SourceCursorBO.stringVal(item.getMetadataJson() == null
                    ? null : item.getMetadataJson().get("objToken"));
            if (objToken.isBlank()) {
                objToken = item.getSourceObjectId();
            }
            List<JsonNode> allBlocks = fetchAllDocxBlocks(source.getTenantId(), objToken, accessToken);
            String parsed = FeishuBlockParser.parseBlocksToText(allBlocks);
            String content = knowledgeMediaEnricher != null
                    ? knowledgeMediaEnricher.enrichFeishuMedia(source.getTenantId(), parsed, accessToken)
                    : parsed;
            if (content.isBlank()) {
                if (hasChildren) {
                    long folderDocId = saveOrUpdateDoc(source, item, parentDocId, KnowledgeDocType.FOLDER,
                            "", buildIngestionConfig(source, item, breadcrumb, ""));
                    updateItemResult(item, folderDocId, "", KnowledgeSourceItemStatus.INDEXED, "");
                    return folderDocId;
                }
                throw new BusinessException(ApiCode.BAD_REQUEST, "飞书文档未提取到有效正文内容");
            }
            String aiSummary = "";
            if (aiEnrich && knowledgeAiEnricher != null) {
                KnowledgeAiEnrichResultBO enriched = knowledgeAiEnricher.enrich(
                        source.getTenantId(), item.getTitle(), content);
                aiSummary = enriched.getSummary();
                content = enriched.getContent();
            }
            String fingerprint = FeishuBlockParser.fingerprint(content);
            if (item.getDocId() != null
                    && fingerprint.equals(item.getContentFingerprint())
                    && item.getLocalStatus() == KnowledgeSourceItemStatus.INDEXED) {
                updateItemResult(item, item.getDocId(), fingerprint, KnowledgeSourceItemStatus.SKIPPED, "");
                return item.getDocId();
            }
            long docId = upsertDocVersionAndIndex(source, item, parentDocId, breadcrumb,
                    content, fingerprint, aiSummary, autoPublish);
            updateItemResult(item, docId, fingerprint, KnowledgeSourceItemStatus.INDEXED, "");
            return docId;
        } catch (BusinessException failure) {
            KnowledgeSourceItemStatus status = (failure.getCode() == ApiCode.FORBIDDEN
                    || failure.getCode() == ApiCode.UNAUTHORIZED)
                    ? KnowledgeSourceItemStatus.ACCESS_LOST
                    : KnowledgeSourceItemStatus.FAILED;
            updateItemResult(item, item.getDocId(), item.getContentFingerprint(), status,
                    truncate(failure.getMessage()));
            log.warn("飞书来源对象处理失败，sourceId={}，itemId={}，status={}，msg={}",
                    source.getSourceId(), item.getItemId(), status, failure.getMessage());
            return null;
        } catch (RuntimeException failure) {
            updateItemResult(item, item.getDocId(), item.getContentFingerprint(),
                    KnowledgeSourceItemStatus.FAILED, truncate(failure.getMessage()));
            log.warn("飞书来源对象处理异常，sourceId={}，itemId={}，msg={}",
                    source.getSourceId(), item.getItemId(), failure.getMessage());
            return null;
        }
    }

    private String buildBreadcrumb(KnowledgeSourceItemPO item, Map<Long, KnowledgeSourceItemPO> itemById) {
        List<String> titles = new ArrayList<>();
        Set<Long> guard = new HashSet<>();
        KnowledgeSourceItemPO cursor = item;
        while (cursor != null && guard.add(cursor.getItemId())) {
            String title = cursor.getTitle() == null ? "" : cursor.getTitle().trim();
            if (!title.isBlank()) {
                titles.add(title);
            }
            cursor = cursor.getParentItemId() == null ? null : itemById.get(cursor.getParentItemId());
        }
        Collections.reverse(titles);
        return String.join(" > ", titles);
    }

    private Map<String, Object> buildIngestionConfig(KnowledgeSourcePO source, KnowledgeSourceItemPO item,
                                                     String breadcrumb, String aiSummary) {
        Map<String, Object> ingestionConfig = new LinkedHashMap<>();
        ingestionConfig.put("sourceId", ConfigRules.text(source.getSourceId()));
        ingestionConfig.put("itemId", ConfigRules.text(item.getItemId()));
        ingestionConfig.put("sourceObjectId", item.getSourceObjectId());
        if (breadcrumb != null && !breadcrumb.isBlank()) {
            ingestionConfig.put("breadcrumbPath", breadcrumb);
        }
        if (aiSummary != null && !aiSummary.isBlank()) {
            ingestionConfig.put("aiSummary", aiSummary);
        }
        if (item.getMetadataJson() != null) {
            ingestionConfig.putAll(item.getMetadataJson());
        }
        return ingestionConfig;
    }

    private List<JsonNode> fetchAllDocxBlocks(long tenantId, String documentId, String accessToken) {
        List<JsonNode> result = new ArrayList<>();
        String pageToken = "";
        boolean hasMore = true;
        while (hasMore) {
            FeishuBlockPageBO page = feishuApiClient.listDocxBlocks(
                    tenantId, documentId, pageToken, BLOCK_PAGE_SIZE, accessToken);
            result.addAll(page.getBlocks());
            hasMore = page.isHasMore() && !page.getPageToken().isBlank();
            pageToken = page.getPageToken();
        }
        return result;
    }

    private long upsertDocVersionAndIndex(KnowledgeSourcePO source, KnowledgeSourceItemPO item, Long parentDocId,
                                          String breadcrumb, String content, String fingerprint,
                                          String aiSummary, boolean autoPublish) {
        Map<String, Object> ingestionConfig = buildIngestionConfig(source, item, breadcrumb, aiSummary);
        long docId = saveOrUpdateDoc(source, item, parentDocId, KnowledgeDocType.TEXT, content, ingestionConfig);
        createDocVersion(source, docId, content, fingerprint, ingestionConfig, autoPublish);
        submitIndexTask(source, docId);
        return docId;
    }

    private long saveOrUpdateDoc(KnowledgeSourcePO source, KnowledgeSourceItemPO item, Long parentDocId,
                                 KnowledgeDocType docType, String content, Map<String, Object> ingestionConfig) {
        Long existingDocId = item.getDocId();
        if (existingDocId != null) {
            KnowledgeDocPO existing = knowledgeDocMapper.selectActiveById(existingDocId, source.getTenantId());
            if (existing != null) {
                KnowledgeDocPO update = new KnowledgeDocPO();
                update.setDocId(existing.getDocId());
                update.setTenantId(source.getTenantId());
                update.setParentId(parentDocId != null ? parentDocId : existing.getParentId());
                update.setName(item.getTitle());
                update.setSourceUrl(item.getSourceUrl());
                update.setContent(content);
                update.setIngestionConfig(ingestionConfig);
                update.setRevision(existing.getRevision());
                update.setLastUpdaterId(source.getCreatorId());
                update.setLastUpdaterName("");
                knowledgeDocMapper.updateByRevision(update);
                return existing.getDocId();
            }
        }
        KnowledgeDocPO doc = new KnowledgeDocPO();
        doc.setDocId(IdWorker.getId());
        doc.setTenantId(source.getTenantId());
        doc.setKnowledgeId(source.getKnowledgeId());
        doc.setParentId(parentDocId);
        doc.setName(item.getTitle());
        doc.setDocType(docType);
        doc.setExtension("");
        doc.setStorageKey("");
        doc.setSourceUrl(item.getSourceUrl());
        doc.setContent(content);
        doc.setSizeBytes((long) content.length());
        doc.setEnabled(Boolean.TRUE);
        KnowledgeIndexStatus initStatus = docType == KnowledgeDocType.FOLDER
                ? KnowledgeIndexStatus.SUCCESS : KnowledgeIndexStatus.PENDING;
        doc.setIndexingStatus(initStatus);
        doc.setEmbedStatus(initStatus);
        doc.setEmbedError("");
        doc.setIngestionConfig(ingestionConfig);
        doc.setRevision(0L);
        doc.setCreatorId(source.getCreatorId());
        doc.setCreatorName("");
        doc.setLastUpdaterId(source.getCreatorId());
        doc.setLastUpdaterName("");
        knowledgeDocMapper.insert(doc);
        return doc.getDocId();
    }

    private void createDocVersion(KnowledgeSourcePO source, long docId, String content,
                                  String fingerprint, Map<String, Object> ingestionConfig, boolean autoPublish) {
        KnowledgeDocVersionPO latest = knowledgeDocVersionMapper.selectLatest(docId, source.getTenantId());
        KnowledgeDocVersionPO version = new KnowledgeDocVersionPO();
        version.setTenantId(source.getTenantId());
        version.setDocVersionId(IdWorker.getId());
        version.setDocId(docId);
        version.setVersionNo(latest == null ? 1 : latest.getVersionNo() + 1);
        version.setSourceFingerprint(fingerprint);
        version.setContent(content);
        version.setIngestionConfig(ingestionConfig);
        version.setStatus(autoPublish ? "PUBLISHED" : "DRAFT");
        version.setErrorMessage("");
        version.setCreatorId(source.getCreatorId());
        version.setCreatorName("");
        version.setLastUpdaterId(source.getCreatorId());
        version.setLastUpdaterName("");
        knowledgeDocVersionMapper.insert(version);
    }

    private void submitIndexTask(KnowledgeSourcePO source, long docId) {
        KnowledgeIndexTaskPO indexTask = new KnowledgeIndexTaskPO();
        indexTask.setTaskId(IdWorker.getId());
        indexTask.setTenantId(source.getTenantId());
        indexTask.setKnowledgeId(source.getKnowledgeId());
        indexTask.setDocId(docId);
        indexTask.setStatus(KnowledgeIndexTaskStatus.PENDING);
        indexTask.setStage(KnowledgeIndexStage.PARSE);
        indexTask.setRetryCount(0);
        indexTask.setErrorMessage("");
        indexTask.setInstanceId("");
        indexTask.setRevision(0L);
        indexTask.setCreatorId(source.getCreatorId());
        indexTask.setCreatorName("");
        indexTask.setLastUpdaterId(source.getCreatorId());
        indexTask.setLastUpdaterName("");
        knowledgeIndexTaskMapper.insert(indexTask);
    }

    private List<KnowledgeSourceItemPO> selectItemsToProcess(long sourceId, SourceCursorBO cursor,
                                                             List<KnowledgeSourceItemPO> allSourceItems) {
        if (!cursor.getRetryItemIds().isEmpty()) {
            return knowledgeSourceItemMapper.selectByItemIds(sourceId, cursor.getRetryItemIds());
        }
        return allSourceItems;
    }

    private void updateItemResult(KnowledgeSourceItemPO item, Long docId, String fingerprint,
                                  KnowledgeSourceItemStatus status, String error) {
        KnowledgeSourceItemPO update = new KnowledgeSourceItemPO();
        update.setItemId(item.getItemId());
        update.setDocId(docId);
        update.setContentFingerprint(fingerprint == null ? "" : fingerprint);
        update.setLocalStatus(status);
        update.setLastError(error == null ? "" : error);
        update.setMetadataJson(item.getMetadataJson() == null ? new LinkedHashMap<>() : item.getMetadataJson());
        knowledgeSourceItemMapper.updateProcessResult(update);
    }

    private void saveProgress(long taskId, KnowledgeSourceTaskStage stage, int total, int success,
                              int failed, SourceCursorBO cursor, AtomicLong revision) {
        KnowledgeSourceTaskPO update = new KnowledgeSourceTaskPO();
        update.setTaskId(taskId);
        update.setStage(stage);
        update.setTotalCount(total);
        update.setSuccessCount(success);
        update.setFailedCount(failed);
        update.setCursorJson(cursor.toMap());
        update.setRevision(revision.get());
        if (knowledgeSourceTaskMapper.updateProgress(update) == 1) {
            revision.incrementAndGet();
        }
    }

    private void finishTask(long taskId, KnowledgeSourceTaskStatus status, KnowledgeSourceTaskStage stage,
                            int total, int success, int failed, SourceCursorBO cursor,
                            String errorMessage, AtomicLong revision) {
        KnowledgeSourceTaskPO update = new KnowledgeSourceTaskPO();
        update.setTaskId(taskId);
        update.setStatus(status);
        update.setStage(stage);
        update.setTotalCount(total);
        update.setSuccessCount(success);
        update.setFailedCount(failed);
        update.setCursorJson(cursor.toMap());
        update.setErrorMessage(errorMessage == null ? "" : errorMessage);
        update.setRevision(revision.get());
        knowledgeSourceTaskMapper.finishTask(update);
    }

    private KnowledgeSourcePO buildSource(KnowledgeSourceCreateDTO request, KnowledgeSourceResolveVO resolved) {
        long actorId = ConfigRules.actor();
        KnowledgeSourcePO source = new KnowledgeSourcePO();
        source.setTenantId(TenantContextUtils.currentTenantId());
        source.setSourceId(IdWorker.getId());
        source.setKnowledgeId(request.getKnowledgeId());
        boolean isWiki = resolved.getSpaceId() != null && !resolved.getSpaceId().isBlank();
        source.setSourceType(isWiki ? KnowledgeSourceType.FEISHU_WIKI : KnowledgeSourceType.FEISHU_DOC);
        String name = request.getSourceName() != null && !request.getSourceName().isBlank()
                ? request.getSourceName().trim()
                : (resolved.getTitle() == null || resolved.getTitle().isBlank()
                        ? request.getUrl().trim() : resolved.getTitle().trim());
        source.setSourceName(name);
        source.setScopeType(KnowledgeSourceScopeType.fromCode(request.getScopeType()));
        source.setAuthMode(KnowledgeSourceAuthMode.fromCode(request.getAuthMode()));
        Map<String, Object> locator = new LinkedHashMap<>();
        locator.put("spaceId", resolved.getSpaceId());
        locator.put("nodeToken", resolved.getNodeToken());
        locator.put("objToken", resolved.getObjToken());
        locator.put("objType", resolved.getObjType());
        locator.put("sourceUrl", resolved.getSourceUrl());
        source.setRootLocator(locator);
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("maxDepth", request.getMaxDepth() == null ? 2 : Math.max(1, request.getMaxDepth()));
        config.put("autoPublish", !Boolean.FALSE.equals(request.getAutoPublish()));
        config.put("aiEnrich", Boolean.TRUE.equals(request.getAiEnrich()));
        if (source.getAuthMode() == KnowledgeSourceAuthMode.USER && request.getUserAccessToken() != null) {
            config.put("userAccessToken", request.getUserAccessToken().trim());
        }
        source.setConfigJson(config);
        source.setStatus(KnowledgeSourceStatus.ENABLED);
        source.setRevision(0L);
        source.setCreatorId(actorId);
        source.setCreatorName("");
        source.setLastUpdaterId(actorId);
        source.setLastUpdaterName("");
        return source;
    }

    private KnowledgeSourceTaskPO buildTask(KnowledgeSourcePO source, KnowledgeSourceTaskType taskType,
                                            KnowledgeSourceTaskStage stage, SourceCursorBO cursor) {
        KnowledgeSourceTaskPO task = new KnowledgeSourceTaskPO();
        task.setTenantId(source.getTenantId());
        task.setTaskId(IdWorker.getId());
        task.setSourceId(source.getSourceId());
        task.setTaskType(taskType);
        task.setStatus(KnowledgeSourceTaskStatus.PENDING);
        task.setStage(stage);
        task.setTotalCount(0);
        task.setSuccessCount(0);
        task.setFailedCount(0);
        task.setCursorJson(cursor.toMap());
        task.setErrorMessage("");
        task.setRetryCount(0);
        task.setInstanceId("");
        task.setRevision(0L);
        return task;
    }

    private KnowledgeSourceTaskPO requireTask(long taskId) {
        Long tenantId = TenantContextUtils.resolveQueryTenantId(null);
        KnowledgeSourceTaskPO task = knowledgeSourceTaskMapper.selectActiveById(taskId, tenantId);
        if (task == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "来源任务不存在");
        }
        TenantContextUtils.assertReadable(task.getTenantId());
        return task;
    }

    private KnowledgeSourcePO requireSource(long sourceId) {
        Long tenantId = TenantContextUtils.resolveQueryTenantId(null);
        KnowledgeSourcePO source = knowledgeSourceMapper.selectActiveById(sourceId, tenantId);
        if (source == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "知识来源不存在");
        }
        TenantContextUtils.assertReadable(source.getTenantId());
        return source;
    }

    private KnowledgeSourceTaskStatus resolveFinalStatus(int success, int failed) {
        if (failed == 0) {
            return KnowledgeSourceTaskStatus.SUCCESS;
        }
        return success > 0 ? KnowledgeSourceTaskStatus.PARTIAL_SUCCESS : KnowledgeSourceTaskStatus.FAILED;
    }

    private boolean isUnfinished(KnowledgeSourceTaskStatus status) {
        return status == KnowledgeSourceTaskStatus.PENDING || status == KnowledgeSourceTaskStatus.RUNNING;
    }

    private String configText(Map<String, Object> config, String key) {
        if (config == null || !config.containsKey(key)) {
            return "";
        }
        return SourceCursorBO.stringVal(config.get(key));
    }

    private int safeInt(Integer value) {
        return value == null ? 0 : value;
    }

    private String instanceId() {
        return knowledgeIndexProperties.getInstanceId().isBlank()
                ? java.net.InetAddress.getLoopbackAddress().getHostName() + ":" + ProcessHandle.current().pid()
                : knowledgeIndexProperties.getInstanceId();
    }

    private String truncate(String message) {
        if (message == null) {
            return "";
        }
        return message.length() <= 1000 ? message : message.substring(0, 1000);
    }
}
