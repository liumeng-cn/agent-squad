package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.model.bo.EmbeddingResultBO;
import com.agentsquad.squad.config.properties.KnowledgeIndexProperties;
import com.agentsquad.squad.converter.KnowledgeIndexTaskConverter;
import com.agentsquad.squad.enums.KnowledgeDocType;
import com.agentsquad.squad.enums.KnowledgeIndexStage;
import com.agentsquad.squad.enums.KnowledgeIndexStatus;
import com.agentsquad.squad.enums.KnowledgeIndexTaskStatus;
import com.agentsquad.squad.enums.ModelCallScene;
import com.agentsquad.squad.mapper.KnowledgeDocMapper;
import com.agentsquad.squad.mapper.KnowledgeIndexTaskMapper;
import com.agentsquad.squad.mapper.KnowledgeMapper;
import com.agentsquad.squad.mapper.KnowledgeSegmentMapper;
import com.agentsquad.squad.model.po.KnowledgeDocPO;
import com.agentsquad.squad.model.po.KnowledgeIndexTaskPO;
import com.agentsquad.squad.model.po.KnowledgePO;
import com.agentsquad.squad.model.po.KnowledgeSegmentPO;
import com.agentsquad.squad.utils.ConfigRules;
import com.agentsquad.squad.utils.KnowledgeChunker;
import com.agentsquad.squad.utils.TenantContextUtils;
import com.agentsquad.squad.model.vo.KnowledgeIndexStatusVO;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 知识库异步索引服务
 * <p>
 * 任务账本驱动解析、分段、调用绑定向量模型真实向量化并落 pgvector；领取与状态迁移全部走带预期状态的条件更新，
 * 多实例下同一任务只会被一个执行者领取，超时任务由看门狗回收。
 */
@Slf4j
@Service
public class KnowledgeIndexService {
    @Resource
    private KnowledgeIndexProperties properties;

    @Resource
    private KnowledgeIndexTaskMapper tasks;

    @Resource
    private KnowledgeDocMapper docs;

    @Resource
    private KnowledgeSegmentMapper segments;

    @Resource
    private KnowledgeMapper knowledges;

    @Resource
    private EmbeddingClient embeddingClient;

    @Resource
    private Executor knowledgeIndexExecutor;

    @Resource
    private TransactionTemplate transactionTemplate;

    /**
     * 提交索引任务
     * <p>
     * 同一文档已有未完成任务时直接返回，避免重复索引。
     */
    public KnowledgeIndexStatusVO submit(long docId, boolean rebuild) {
        KnowledgeDocPO doc = docs.selectActiveById(docId, TenantContextUtils.resolveQueryTenantId(null));
        if (doc == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "文档不存在");
        }
        TenantContextUtils.assertReadable(doc.getTenantId());
        KnowledgeIndexTaskPO running = tasks.selectLatestByDoc(docId);
        if (!rebuild && running != null && isUnfinished(running.getStatus())) {
            return statusOf(running);
        }
        KnowledgeIndexTaskPO task = new KnowledgeIndexTaskPO();
        task.setTaskId(IdWorker.getId());
        task.setTenantId(doc.getTenantId());
        task.setKnowledgeId(doc.getKnowledgeId());
        task.setDocId(docId);
        task.setStatus(KnowledgeIndexTaskStatus.PENDING);
        task.setStage(KnowledgeIndexStage.PARSE);
        task.setRetryCount(0);
        task.setErrorMessage("");
        task.setInstanceId("");
        task.setRevision(0L);
        task.setCreatorId(ConfigRules.actor());
        task.setCreatorName("");
        task.setLastUpdaterId(ConfigRules.actor());
        task.setLastUpdaterName("");
        tasks.insert(task);
        log.info("知识库索引任务已提交，taskId={}，docId={}", task.getTaskId(), docId);
        return statusOf(task);
    }

    /**
     * 查询文档最新任务状态
     */
    public KnowledgeIndexStatusVO status(long docId) {
        KnowledgeIndexTaskPO task = tasks.selectLatestByDoc(docId);
        if (task == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "该文档暂无索引任务");
        }
        TenantContextUtils.assertReadable(task.getTenantId());
        return statusOf(task);
    }

    /**
     * 轮询领取待处理任务
     */
    @Scheduled(fixedDelayString = "${agentsquad.v2.knowledge-index.poll-interval-ms:3000}")
    public void pollPendingTasks() {
        if (!properties.isEnabled()) {
            return;
        }
        for (KnowledgeIndexTaskPO task : tasks.selectPending(properties.getPollBatchSize())) {
            KnowledgeIndexTaskPO claim = new KnowledgeIndexTaskPO();
            claim.setTaskId(task.getTaskId());
            claim.setRevision(task.getRevision());
            claim.setInstanceId(instanceId());
            claim.setLastUpdaterId(0L);
            if (tasks.claimTask(claim) == 1) {
                knowledgeIndexExecutor.execute(() -> runQuietly(task, task.getRevision() + 1));
            }
        }
    }

    /**
     * 执行单个任务，异常只落失败状态不外抛
     */
    private void runQuietly(KnowledgeIndexTaskPO task, long revision) {
        AtomicLong currentRevision = new AtomicLong(revision);
        AtomicReference<KnowledgeIndexStage> currentStage = new AtomicReference<>(KnowledgeIndexStage.PARSE);
        Instant startedAt = Instant.now();
        try {
            runTask(task, currentRevision, currentStage, startedAt);
        } catch (RuntimeException failure) {
            log.warn("知识库索引任务失败，taskId={}，stage={}，msg={}",
                    task.getTaskId(), currentStage.get(), failure.getMessage());
            finishTask(task.getTaskId(), KnowledgeIndexTaskStatus.FAILED, currentStage.get(),
                    truncate(failure.getMessage()), currentRevision.get());
            markDocFailure(task, startedAt, truncate(failure.getMessage()));
        }
    }

    /**
     * 按阶段推进索引任务
     */
    private void runTask(KnowledgeIndexTaskPO task, AtomicLong currentRevision,
                         AtomicReference<KnowledgeIndexStage> currentStage, Instant startedAt) {
        long taskId = task.getTaskId();
        KnowledgeDocPO doc = docs.selectActiveById(task.getDocId(), null);
        if (doc == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "索引目标文档已删除");
        }
        if (doc.getDocType() == KnowledgeDocType.FOLDER) {
            markDocIndexed(doc, KnowledgeIndexStatus.SUCCESS, startedAt, "");
            finishTask(taskId, KnowledgeIndexTaskStatus.SUCCESS, KnowledgeIndexStage.PERSIST, "", currentRevision.get());
            return;
        }
        KnowledgePO knowledge = knowledges.selectActiveById(task.getKnowledgeId(), null);
        if (knowledge == null || knowledge.getEmbeddingModelId() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "知识库未绑定向量模型，无法建立向量索引");
        }
        long embeddingModelId = knowledge.getEmbeddingModelId();
        advanceStage(taskId, KnowledgeIndexStage.CHUNK, currentRevision, currentStage);
        String indexableContent = resolveIndexableContent(doc);
        List<String> chunks = KnowledgeChunker.chunk(
                indexableContent, resolveBreadcrumb(doc), properties.getChunkSize(), properties.getChunkOverlap());
        if (chunks.isEmpty()) {
            transactionTemplate.executeWithoutResult(status -> segments.deleteByDoc(doc.getDocId(), 0L));
            markDocIndexed(doc, KnowledgeIndexStatus.SUCCESS, startedAt, "");
            finishTask(taskId, KnowledgeIndexTaskStatus.SUCCESS, KnowledgeIndexStage.PERSIST, "", currentRevision.get());
            log.info("知识库索引任务跳过空切片文档，taskId={}，docId={}", taskId, task.getDocId());
            return;
        }
        advanceStage(taskId, KnowledgeIndexStage.EMBED, currentRevision, currentStage);
        Instant embedStartTime = Instant.now();
        EmbeddingResultBO embedding = embeddingClient.embed(embeddingModelId, task.getTenantId(), chunks,
                ModelCallScene.KNOWLEDGE_INDEX, String.valueOf(taskId));
        advanceStage(taskId, KnowledgeIndexStage.PERSIST, currentRevision, currentStage);
        transactionTemplate.executeWithoutResult(
                status -> persistChunks(task, doc, chunks, embedding, embeddingModelId));
        markDocIndexed(doc, KnowledgeIndexStatus.SUCCESS, embedStartTime, "");
        finishTask(taskId, KnowledgeIndexTaskStatus.SUCCESS, KnowledgeIndexStage.PERSIST, "", currentRevision.get());
        log.info("知识库索引任务完成，taskId={}，docId={}，chunks={}", taskId, task.getDocId(), chunks.size());
    }

    /**
     * 推进阶段并同步本地修订号
     */
    private void advanceStage(long taskId, KnowledgeIndexStage stage, AtomicLong currentRevision,
                              AtomicReference<KnowledgeIndexStage> currentStage) {
        KnowledgeIndexTaskPO update = new KnowledgeIndexTaskPO();
        update.setTaskId(taskId);
        update.setStage(stage);
        update.setRevision(currentRevision.get());
        update.setLastUpdaterId(0L);
        tasks.updateStage(update);
        currentRevision.incrementAndGet();
        currentStage.set(stage);
    }

    /**
     * 解析可切片正文，图文对照页按配置剔除脏 OCR 折叠块
     */
    private String resolveIndexableContent(KnowledgeDocPO doc) {
        String raw = doc.getContent() == null ? "" : doc.getContent();
        if (doc.getIngestionConfig() != null && Boolean.TRUE.equals(doc.getIngestionConfig().get("skipOcrDetails"))) {
            return KnowledgeChunker.stripOcrDetails(raw);
        }
        return raw;
    }

    /**
     * 解析文档路径面包屑，优先取来源导入记录的层级路径
     */
    private String resolveBreadcrumb(KnowledgeDocPO doc) {
        if (doc.getIngestionConfig() != null && doc.getIngestionConfig().get("breadcrumbPath") != null) {
            String path = String.valueOf(doc.getIngestionConfig().get("breadcrumbPath")).trim();
            if (!path.isBlank()) {
                return path;
            }
        }
        return doc.getName() == null ? "" : doc.getName().trim();
    }

    /**
     * 重建切片、写入向量并落库
     */
    private void persistChunks(KnowledgeIndexTaskPO task, KnowledgeDocPO doc, List<String> chunks,
                               EmbeddingResultBO embedding, long embeddingModelId) {
        segments.deleteByDoc(doc.getDocId(), 0L);
        for (int index = 0; index < chunks.size(); index++) {
            String content = chunks.get(index);
            KnowledgeSegmentPO segment = new KnowledgeSegmentPO();
            segment.setSegmentId(IdWorker.getId());
            segment.setTenantId(task.getTenantId());
            segment.setDocId(doc.getDocId());
            segment.setKnowledgeId(task.getKnowledgeId());
            segment.setIndexHash(KnowledgeSegmentService.hash(content));
            segment.setName(doc.getName());
            segment.setPositionNo(index);
            segment.setContent(content);
            segment.setStatus(KnowledgeIndexStatus.SUCCESS);
            segment.setEnabled(Boolean.TRUE);
            segment.setRevision(0L);
            segment.setCreatorId(0L);
            segment.setCreatorName("");
            segment.setLastUpdaterId(0L);
            segment.setLastUpdaterName("");
            segments.insert(segment);
            segments.updateEmbedding(segment.getSegmentId(), task.getTenantId(),
                    EmbeddingClient.vectorLiteral(embedding.getVectors().get(index)), embeddingModelId);
        }
    }

    /**
     * 回写文档索引状态
     */
    private void markDocIndexed(KnowledgeDocPO doc, KnowledgeIndexStatus status, Instant startTime, String error) {
        KnowledgeDocPO update = new KnowledgeDocPO();
        update.setDocId(doc.getDocId());
        update.setRevision(doc.getRevision());
        update.setIndexingStatus(status);
        update.setEmbedStatus(status);
        update.setEmbedError(error);
        update.setEmbedStartTime(startTime);
        update.setEmbedEndTime(Instant.now());
        update.setLastUpdaterId(0L);
        update.setLastUpdaterName("");
        docs.updateIndexStatus(update);
    }

    /**
     * 回写文档索引失败状态
     */
    private void markDocFailure(KnowledgeIndexTaskPO task, Instant startTime, String error) {
        KnowledgeDocPO doc = docs.selectActiveById(task.getDocId(), null);
        if (doc != null) {
            markDocIndexed(doc, KnowledgeIndexStatus.FAILED, startTime, error);
        }
    }

    /**
     * 结束任务
     */
    private void finishTask(long taskId, KnowledgeIndexTaskStatus status, KnowledgeIndexStage stage,
                           String error, long revision) {
        KnowledgeIndexTaskPO update = new KnowledgeIndexTaskPO();
        update.setTaskId(taskId);
        update.setStatus(status);
        update.setStage(stage);
        update.setErrorMessage(error);
        update.setRetryCount(0);
        update.setRevision(revision);
        update.setLastUpdaterId(0L);
        tasks.finishTask(update);
    }

    /**
     * 投影任务状态视图
     */
    private KnowledgeIndexStatusVO statusOf(KnowledgeIndexTaskPO task) {
        return KnowledgeIndexTaskConverter.toStatusVO(task, segments.countByDoc(task.getDocId()));
    }

    /**
     * 是否为未结束状态
     */
    private boolean isUnfinished(KnowledgeIndexTaskStatus status) {
        return status == KnowledgeIndexTaskStatus.PENDING || status == KnowledgeIndexTaskStatus.RUNNING;
    }

    /**
     * 当前实例标识
     */
    private String instanceId() {
        return properties.getInstanceId().isBlank()
                ? java.net.InetAddress.getLoopbackAddress().getHostName() + ":" + ProcessHandle.current().pid()
                : properties.getInstanceId();
    }

    /**
     * 截断错误信息
     */
    private String truncate(String message) {
        if (message == null) {
            return "";
        }
        return message.length() <= 1000 ? message : message.substring(0, 1000);
    }
}
