package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.enums.KnowledgeDocRole;
import com.agentsquad.squad.enums.KnowledgeDocType;
import com.agentsquad.squad.enums.KnowledgeIndexStatus;
import com.agentsquad.squad.enums.KnowledgeRelationVerification;
import com.agentsquad.squad.mapper.KnowledgeDocMapper;
import com.agentsquad.squad.mapper.KnowledgeMapper;
import com.agentsquad.squad.mapper.KnowledgeRelationMapper;
import com.agentsquad.squad.model.dto.KnowledgeBundleImportDTO;
import com.agentsquad.squad.model.po.KnowledgeDocPO;
import com.agentsquad.squad.model.po.KnowledgePO;
import com.agentsquad.squad.model.po.KnowledgeRelationPO;
import com.agentsquad.squad.model.vo.KnowledgeBundleImportVO;
import com.agentsquad.squad.utils.ConfigRules;
import com.agentsquad.squad.utils.KnowledgeMarkdownUtils;
import com.agentsquad.squad.utils.TenantContextUtils;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 渐进式知识包导入服务
 * <p>
 * 按目录结构与可选 manifest.json 幂等落库文档树、精炼摘要与实体关系，跳过原始 JSON 与图片二进制，
 * 并在事务提交后按需为新增或变更文档提交异步向量索引任务。
 */
@Slf4j
@Service
public class KnowledgeBundleImportService {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private static final TypeReference<List<Map<String, Object>>> LIST_MAP_TYPE = new TypeReference<>() {
    };

    @Resource
    private KnowledgeMapper knowledgeMapper;

    @Resource
    private KnowledgeDocMapper knowledgeDocMapper;

    @Resource
    private KnowledgeRelationMapper knowledgeRelationMapper;

    @Resource
    private KnowledgeIndexService knowledgeIndexService;

    @Resource
    private TransactionTemplate transactionTemplate;

    /**
     * 导入本地渐进式知识包目录
     */
    public KnowledgeBundleImportVO importBundle(KnowledgeBundleImportDTO request) {
        long knowledgeId = request.getKnowledgeId();
        KnowledgePO knowledge = knowledgeMapper.selectActiveById(knowledgeId, TenantContextUtils.resolveQueryTenantId(null));
        if (knowledge == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "知识库不存在");
        }
        TenantContextUtils.assertReadable(knowledge.getTenantId());
        Path root = Path.of(request.getBundlePath().trim()).toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "知识包目录不存在：" + root);
        }

        KnowledgeBundleImportVO summary = new KnowledgeBundleImportVO();
        summary.setKnowledgeId(String.valueOf(knowledgeId));
        long tenantId = knowledge.getTenantId();
        long actorId = ConfigRules.actor();
        List<Long> pendingIndexDocIds = new ArrayList<>();
        Map<String, Long> tokenToDocId = new HashMap<>();
        Map<String, Map<String, Object>> nodeMetaByDetailPath = new HashMap<>();
        loadManifest(root, nodeMetaByDetailPath, summary.getWarnings());

        importRootDocs(root, tenantId, knowledgeId, actorId, pendingIndexDocIds, summary);
        importFolderDocs(root, "02-topics", "02-topics", KnowledgeDocRole.TOPIC, false,
                tenantId, knowledgeId, actorId, nodeMetaByDetailPath, tokenToDocId, pendingIndexDocIds, summary);
        importDetailDocs(root, tenantId, knowledgeId, actorId, nodeMetaByDetailPath, tokenToDocId, pendingIndexDocIds, summary);
        importFolderDocs(root, "04-relations", "04-relations", KnowledgeDocRole.ONTOLOGY, false,
                tenantId, knowledgeId, actorId, nodeMetaByDetailPath, tokenToDocId, pendingIndexDocIds, summary);
        importReferenceDocs(root, tenantId, knowledgeId, actorId, pendingIndexDocIds, summary);

        int relCount = importRelations(root, tenantId, knowledgeId, actorId, tokenToDocId,
                Boolean.TRUE.equals(request.getIncludeBoardEdges()), summary.getWarnings());
        summary.setRelationsImported(relCount);

        if (Boolean.TRUE.equals(request.getAutoIndex())) {
            int submitted = 0;
            for (Long docId : pendingIndexDocIds) {
                knowledgeIndexService.submit(docId, true);
                submitted++;
            }
            summary.setIndexTasksSubmitted(submitted);
        }
        log.info("渐进式知识包导入完成，knowledgeId={}，created={}，updated={}，skipped={}，relations={}，indexTasks={}",
                knowledgeId, summary.getCreatedDocs(), summary.getUpdatedDocs(), summary.getSkippedDocs(),
                summary.getRelationsImported(), summary.getIndexTasksSubmitted());
        return summary;
    }

    private void loadManifest(Path root, Map<String, Map<String, Object>> nodeMetaByDetailPath, List<String> warnings) {
        Path manifestPath = root.resolve("manifest.json");
        if (!Files.isRegularFile(manifestPath)) {
            return;
        }
        try {
            Map<String, Object> manifest = JSON.readValue(Files.readString(manifestPath, StandardCharsets.UTF_8), MAP_TYPE);
            Object rawNodes = manifest.get("nodes");
            if (!(rawNodes instanceof List<?> nodes)) {
                return;
            }
            for (Object item : nodes) {
                if (!(item instanceof Map<?, ?> rawMap)) {
                    continue;
                }
                Map<String, Object> node = castStringMap(rawMap);
                String detailFile = stringValue(node.get("detail_file"));
                if (!detailFile.isBlank()) {
                    nodeMetaByDetailPath.put(normalizeKey(detailFile), node);
                }
            }
        } catch (IOException failure) {
            warnings.add("manifest.json 解析失败，已降级为目录扫描：" + failure.getMessage());
        }
    }

    private void importRootDocs(Path root, long tenantId, long knowledgeId, long actorId,
                                List<Long> pendingIndexDocIds, KnowledgeBundleImportVO summary) {
        upsertMarkdownFileIfExists(root.resolve("00-index.md"), "00-index.md", null, KnowledgeDocRole.INDEX,
                "入口导航", null, false, tenantId, knowledgeId, actorId, new HashMap<>(), pendingIndexDocIds, summary);
        upsertMarkdownFileIfExists(root.resolve("01-overview.md"), "01-overview.md", null, KnowledgeDocRole.OVERVIEW,
                "业务全景", null, false, tenantId, knowledgeId, actorId, new HashMap<>(), pendingIndexDocIds, summary);
    }

    private void importDetailDocs(Path root, long tenantId, long knowledgeId, long actorId,
                                  Map<String, Map<String, Object>> nodeMetaByDetailPath,
                                  Map<String, Long> tokenToDocId,
                                  List<Long> pendingIndexDocIds,
                                  KnowledgeBundleImportVO summary) {
        Path detailsDir = root.resolve("03-details");
        if (!Files.isDirectory(detailsDir)) {
            return;
        }
        long folderId = ensureFolder(tenantId, knowledgeId, actorId, null, "03-details", "03-details", KnowledgeDocRole.DETAIL);
        List<Path> files = listMarkdownFiles(detailsDir);
        Map<String, Path> fileBySourceKey = new LinkedHashMap<>();
        for (Path file : files) {
            fileBySourceKey.put(normalizeKey(root.relativize(file).toString()), file);
        }
        // 按目录深度升序写入，使子页面可优先关联父页面元数据
        List<Map.Entry<String, Path>> entries = new ArrayList<>(fileBySourceKey.entrySet());
        entries.sort(Comparator.comparingInt(entry -> {
            Map<String, Object> node = nodeMetaByDetailPath.get(entry.getKey());
            Object depth = node == null ? null : node.get("depth");
            return depth instanceof Number number ? number.intValue() : 999;
        }));
        for (Map.Entry<String, Path> entry : entries) {
            String sourceKey = entry.getKey();
            Map<String, Object> nodeMeta = nodeMetaByDetailPath.get(sourceKey);
            String breadcrumb = buildBreadcrumb(nodeMeta, "03-details");
            Long docId = upsertMarkdownFile(entry.getValue(), sourceKey, folderId, KnowledgeDocRole.DETAIL,
                    breadcrumb, nodeMeta, false, tenantId, knowledgeId, actorId, tokenToDocId, pendingIndexDocIds, summary);
            if (docId != null && nodeMeta != null) {
                String token = stringValue(nodeMeta.get("node_token"));
                if (!token.isBlank()) {
                    tokenToDocId.put(token, docId);
                }
            }
        }
    }

    private void importReferenceDocs(Path root, long tenantId, long knowledgeId, long actorId,
                                     List<Long> pendingIndexDocIds, KnowledgeBundleImportVO summary) {
        Path refDir = root.resolve("05-reference");
        if (!Files.isDirectory(refDir)) {
            return;
        }
        long refFolderId = ensureFolder(tenantId, knowledgeId, actorId, null, "05-reference", "05-reference", KnowledgeDocRole.REFERENCE);
        Map<String, Long> emptyTokenMap = new HashMap<>();
        for (Path file : listMarkdownFiles(refDir)) {
            String fileName = file.getFileName().toString();
            if ("README.md".equalsIgnoreCase(fileName)) {
                continue;
            }
            String sourceKey = normalizeKey(root.relativize(file).toString());
            upsertMarkdownFile(file, sourceKey, refFolderId, KnowledgeDocRole.REFERENCE,
                    "05-reference/" + fileName, null, false, tenantId, knowledgeId, actorId, emptyTokenMap, pendingIndexDocIds, summary);
        }
        importSubFolderDocs(root, refDir, refFolderId, "tables", "05-reference/tables", false,
                tenantId, knowledgeId, actorId, pendingIndexDocIds, summary);
        importSubFolderDocs(root, refDir, refFolderId, "attachments", "05-reference/attachments", false,
                tenantId, knowledgeId, actorId, pendingIndexDocIds, summary);
        importSubFolderDocs(root, refDir, refFolderId, "images", "05-reference/images", true,
                tenantId, knowledgeId, actorId, pendingIndexDocIds, summary);
    }

    private void importSubFolderDocs(Path root, Path parentDir, long parentFolderId, String subName, String folderSourceKey,
                                     boolean skipOcrDetails, long tenantId, long knowledgeId, long actorId,
                                     List<Long> pendingIndexDocIds, KnowledgeBundleImportVO summary) {
        Path subDir = parentDir.resolve(subName);
        if (!Files.isDirectory(subDir)) {
            return;
        }
        long subFolderId = ensureFolder(tenantId, knowledgeId, actorId, parentFolderId, folderSourceKey, subName, KnowledgeDocRole.REFERENCE);
        Map<String, Long> emptyTokenMap = new HashMap<>();
        for (Path file : listMarkdownFiles(subDir)) {
            String sourceKey = normalizeKey(root.relativize(file).toString());
            upsertMarkdownFile(file, sourceKey, subFolderId, KnowledgeDocRole.REFERENCE,
                    folderSourceKey + "/" + file.getFileName(), null, skipOcrDetails,
                    tenantId, knowledgeId, actorId, emptyTokenMap, pendingIndexDocIds, summary);
        }
    }

    private void importFolderDocs(Path root, String dirName, String folderName, KnowledgeDocRole role,
                                  boolean skipOcrDetails, long tenantId, long knowledgeId, long actorId,
                                  Map<String, Map<String, Object>> nodeMetaByDetailPath,
                                  Map<String, Long> tokenToDocId,
                                  List<Long> pendingIndexDocIds,
                                  KnowledgeBundleImportVO summary) {
        Path dir = root.resolve(dirName);
        if (!Files.isDirectory(dir)) {
            return;
        }
        long folderId = ensureFolder(tenantId, knowledgeId, actorId, null, dirName, folderName, role);
        for (Path file : listMarkdownFiles(dir)) {
            String sourceKey = normalizeKey(root.relativize(file).toString());
            Map<String, Object> nodeMeta = nodeMetaByDetailPath.get(sourceKey);
            upsertMarkdownFile(file, sourceKey, folderId, role, dirName + "/" + file.getFileName(),
                    nodeMeta, skipOcrDetails, tenantId, knowledgeId, actorId, tokenToDocId, pendingIndexDocIds, summary);
        }
    }

    private void upsertMarkdownFileIfExists(Path file, String sourceKey, Long parentId, KnowledgeDocRole role,
                                            String breadcrumb, Map<String, Object> nodeMeta, boolean skipOcrDetails,
                                            long tenantId, long knowledgeId, long actorId,
                                            Map<String, Long> tokenToDocId,
                                            List<Long> pendingIndexDocIds,
                                            KnowledgeBundleImportVO summary) {
        if (!Files.isRegularFile(file)) {
            return;
        }
        upsertMarkdownFile(file, sourceKey, parentId, role, breadcrumb, nodeMeta, skipOcrDetails,
                tenantId, knowledgeId, actorId, tokenToDocId, pendingIndexDocIds, summary);
    }

    private Long upsertMarkdownFile(Path file, String sourceKey, Long parentId, KnowledgeDocRole role,
                                    String breadcrumb, Map<String, Object> nodeMeta, boolean skipOcrDetails,
                                    long tenantId, long knowledgeId, long actorId,
                                    Map<String, Long> tokenToDocId,
                                    List<Long> pendingIndexDocIds,
                                    KnowledgeBundleImportVO summary) {
        String content;
        try {
            content = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException failure) {
            summary.getWarnings().add("读取文件失败：" + sourceKey + "，" + failure.getMessage());
            return null;
        }
        String fallbackName = stripExtension(file.getFileName().toString());
        String title = resolveDocTitle(nodeMeta, content, fallbackName);
        String contentHash = KnowledgeMarkdownUtils.sha256(content);
        String docSummary = resolveDocSummary(nodeMeta, content, role);
        String sourceUrl = nodeMeta == null ? "" : stringValue(nodeMeta.get("source_url"));

        Map<String, Object> ingestionConfig = new LinkedHashMap<>();
        ingestionConfig.put("breadcrumbPath", breadcrumb);
        if (skipOcrDetails) {
            ingestionConfig.put("skipOcrDetails", Boolean.TRUE);
        }

        Map<String, Object> metaJson = buildMetaJson(nodeMeta, title, contentHash, skipOcrDetails);
        KnowledgeDocPO existing = knowledgeDocMapper.selectBySourceKey(knowledgeId, sourceKey);
        if (existing != null) {
            String oldHash = existing.getMetaJson() == null ? "" : stringValue(existing.getMetaJson().get("contentSha256"));
            if (contentHash.equals(oldHash) && role == existing.getDocRole()) {
                summary.setSkippedDocs(summary.getSkippedDocs() + 1);
                return existing.getDocId();
            }
            existing.setParentId(parentId);
            existing.setName(title);
            existing.setDocRole(role);
            existing.setSourceUrl(sourceUrl);
            existing.setSummary(docSummary);
            existing.setContent(content);
            existing.setSizeBytes((long) content.getBytes(StandardCharsets.UTF_8).length);
            existing.setIngestionConfig(ingestionConfig);
            existing.setMetaJson(metaJson);
            existing.setLastUpdaterId(actorId);
            existing.setLastUpdaterName("");
            transactionTemplate.executeWithoutResult(status -> {
                if (knowledgeDocMapper.updateBundleDoc(existing) != 1) {
                    throw new BusinessException(ApiCode.CONFLICT, "文档已变化，请重试导入：" + sourceKey);
                }
            });
            pendingIndexDocIds.add(existing.getDocId());
            summary.setUpdatedDocs(summary.getUpdatedDocs() + 1);
            return existing.getDocId();
        }

        KnowledgeDocPO doc = new KnowledgeDocPO();
        doc.setDocId(IdWorker.getId());
        doc.setTenantId(tenantId);
        doc.setKnowledgeId(knowledgeId);
        doc.setParentId(parentId);
        doc.setName(title);
        doc.setDocType(KnowledgeDocType.TEXT);
        doc.setExtension("md");
        doc.setStorageKey("");
        doc.setSourceUrl(sourceUrl);
        doc.setContent(content);
        doc.setSizeBytes((long) content.getBytes(StandardCharsets.UTF_8).length);
        doc.setEnabled(Boolean.TRUE);
        doc.setIndexingStatus(KnowledgeIndexStatus.PENDING);
        doc.setEmbedStatus(KnowledgeIndexStatus.PENDING);
        doc.setEmbedError("");
        doc.setIngestionConfig(ingestionConfig);
        doc.setDocRole(role);
        doc.setSourceKey(sourceKey);
        doc.setSummary(docSummary);
        doc.setMetaJson(metaJson);
        doc.setRevision(0L);
        doc.setCreatorId(actorId);
        doc.setCreatorName("");
        doc.setLastUpdaterId(actorId);
        doc.setLastUpdaterName("");
        transactionTemplate.executeWithoutResult(status -> knowledgeDocMapper.insert(doc));
        pendingIndexDocIds.add(doc.getDocId());
        summary.setCreatedDocs(summary.getCreatedDocs() + 1);
        return doc.getDocId();
    }

    private long ensureFolder(long tenantId, long knowledgeId, long actorId, Long parentId,
                              String sourceKey, String name, KnowledgeDocRole role) {
        KnowledgeDocPO existing = knowledgeDocMapper.selectBySourceKey(knowledgeId, sourceKey);
        if (existing != null) {
            return existing.getDocId();
        }
        KnowledgeDocPO folder = new KnowledgeDocPO();
        folder.setDocId(IdWorker.getId());
        folder.setTenantId(tenantId);
        folder.setKnowledgeId(knowledgeId);
        folder.setParentId(parentId);
        folder.setName(name);
        folder.setDocType(KnowledgeDocType.FOLDER);
        folder.setExtension("");
        folder.setStorageKey("");
        folder.setSourceUrl("");
        folder.setContent("");
        folder.setSizeBytes(0L);
        folder.setEnabled(Boolean.TRUE);
        folder.setIndexingStatus(KnowledgeIndexStatus.SUCCESS);
        folder.setEmbedStatus(KnowledgeIndexStatus.SUCCESS);
        folder.setEmbedError("");
        folder.setIngestionConfig(Map.of());
        folder.setDocRole(role);
        folder.setSourceKey(sourceKey);
        folder.setSummary("");
        folder.setMetaJson(Map.of("folder", Boolean.TRUE));
        folder.setRevision(0L);
        folder.setCreatorId(actorId);
        folder.setCreatorName("");
        folder.setLastUpdaterId(actorId);
        folder.setLastUpdaterName("");
        transactionTemplate.executeWithoutResult(status -> knowledgeDocMapper.insert(folder));
        return folder.getDocId();
    }

    private int importRelations(Path root, long tenantId, long knowledgeId, long actorId,
                                Map<String, Long> tokenToDocId, boolean includeBoardEdges, List<String> warnings) {
        List<String> activeKeys = new ArrayList<>();
        int count = 0;
        Path relationsPath = root.resolve("04-relations/relations.json");
        if (Files.isRegularFile(relationsPath)) {
            count += upsertRelationsFile(relationsPath, KnowledgeRelationVerification.VERIFIED,
                    tenantId, knowledgeId, actorId, tokenToDocId, activeKeys, warnings);
        }
        if (includeBoardEdges) {
            Path boardPath = root.resolve("04-relations/board-edges.json");
            if (Files.isRegularFile(boardPath)) {
                count += upsertRelationsFile(boardPath, KnowledgeRelationVerification.REFERENCE,
                        tenantId, knowledgeId, actorId, tokenToDocId, activeKeys, warnings);
            }
        }
        if (!activeKeys.isEmpty()) {
            transactionTemplate.executeWithoutResult(
                    status -> knowledgeRelationMapper.softDeleteMissingKeys(knowledgeId, activeKeys, actorId));
        }
        return count;
    }

    private int upsertRelationsFile(Path file, KnowledgeRelationVerification verification,
                                    long tenantId, long knowledgeId, long actorId,
                                    Map<String, Long> tokenToDocId, List<String> activeKeys, List<String> warnings) {
        int count = 0;
        try {
            List<Map<String, Object>> rows = JSON.readValue(Files.readString(file, StandardCharsets.UTF_8), LIST_MAP_TYPE);
            for (Map<String, Object> row : rows) {
                String subject = truncate(stringValue(row.get("subject")), 120);
                String predicate = truncate(stringValue(row.get("predicate")), 120);
                String object = truncate(stringValue(row.get("object")), 120);
                if (subject.isBlank() || predicate.isBlank() || object.isBlank()) {
                    continue;
                }
                String condition = truncate(stringValue(row.get("condition")), 1000);
                String relationKey = verification.getCode().toLowerCase() + ":"
                        + KnowledgeMarkdownUtils.sha256(subject + "|" + predicate + "|" + object).substring(0, 24);
                activeKeys.add(relationKey);

                List<String> evidenceTokens = toStringList(row.get("evidence"));
                List<Long> evidenceDocIds = new ArrayList<>();
                for (String token : evidenceTokens) {
                    Long docId = tokenToDocId.get(token);
                    if (docId != null && !evidenceDocIds.contains(docId)) {
                        evidenceDocIds.add(docId);
                    }
                }
                String cardinality = inferCardinality(condition);
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("sourceFile", file.getFileName().toString());
                if (row.get("source") != null) {
                    meta.put("source", row.get("source"));
                }

                KnowledgeRelationPO existing = knowledgeRelationMapper.selectByKey(knowledgeId, relationKey);
                if (existing != null) {
                    existing.setSubjectName(subject);
                    existing.setPredicate(predicate);
                    existing.setObjectName(object);
                    existing.setConditionText(condition);
                    existing.setCardinality(cardinality);
                    existing.setVerification(verification);
                    existing.setEvidenceDocIds(evidenceDocIds);
                    existing.setEvidenceTokens(evidenceTokens);
                    existing.setMetaJson(meta);
                    existing.setLastUpdaterId(actorId);
                    existing.setLastUpdaterName("");
                    transactionTemplate.executeWithoutResult(status -> knowledgeRelationMapper.updateByRevision(existing));
                } else {
                    KnowledgeRelationPO relation = new KnowledgeRelationPO();
                    relation.setRelationId(IdWorker.getId());
                    relation.setTenantId(tenantId);
                    relation.setKnowledgeId(knowledgeId);
                    relation.setRelationKey(relationKey);
                    relation.setSubjectName(subject);
                    relation.setSubjectAliases(List.of());
                    relation.setPredicate(predicate);
                    relation.setObjectName(object);
                    relation.setObjectAliases(List.of());
                    relation.setConditionText(condition);
                    relation.setCardinality(cardinality);
                    relation.setVerification(verification);
                    relation.setEvidenceDocIds(evidenceDocIds);
                    relation.setEvidenceTokens(evidenceTokens);
                    relation.setMetaJson(meta);
                    relation.setRevision(0L);
                    relation.setCreatorId(actorId);
                    relation.setCreatorName("");
                    relation.setLastUpdaterId(actorId);
                    relation.setLastUpdaterName("");
                    transactionTemplate.executeWithoutResult(status -> knowledgeRelationMapper.insert(relation));
                }
                count++;
            }
        } catch (IOException failure) {
            warnings.add("关系文件解析失败：" + file.getFileName() + "，" + failure.getMessage());
        }
        return count;
    }

    private List<Path> listMarkdownFiles(Path dir) {
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase().endsWith(".md"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .toList();
        } catch (IOException failure) {
            throw new BusinessException(ApiCode.INTERNAL_ERROR, "扫描知识包目录失败：" + dir);
        }
    }

    private String resolveDocTitle(Map<String, Object> nodeMeta, String content, String fallbackName) {
        if (nodeMeta != null) {
            String title = stringValue(nodeMeta.get("title"));
            if (!title.isBlank()) {
                return truncate(title, 250);
            }
        }
        return truncate(KnowledgeMarkdownUtils.extractTitle(content, fallbackName), 250);
    }

    private String resolveDocSummary(Map<String, Object> nodeMeta, String content, KnowledgeDocRole role) {
        if (nodeMeta != null) {
            String summary = stringValue(nodeMeta.get("summary"));
            if (!summary.isBlank()) {
                return summary;
            }
        }
        return KnowledgeMarkdownUtils.extractSummary(content, role);
    }

    private String buildBreadcrumb(Map<String, Object> nodeMeta, String fallback) {
        if (nodeMeta != null && nodeMeta.get("path") instanceof List<?> pathItems && !pathItems.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (Object part : pathItems) {
                String text = stringValue(part);
                if (!text.isBlank()) {
                    parts.add(text);
                }
            }
            if (!parts.isEmpty()) {
                return String.join(" / ", parts);
            }
        }
        return fallback;
    }

    private Map<String, Object> buildMetaJson(Map<String, Object> nodeMeta, String title, String contentHash, boolean skipOcrDetails) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("contentSha256", contentHash);
        meta.put("skipOcrDetails", skipOcrDetails);
        if (title.contains("废弃")) {
            meta.put("deprecated", Boolean.TRUE);
        }
        if (title.contains("暂停")) {
            meta.put("paused", Boolean.TRUE);
        }
        if (nodeMeta != null) {
            putIfNotBlank(meta, "nodeToken", stringValue(nodeMeta.get("node_token")));
            putIfNotBlank(meta, "parentNodeToken", stringValue(nodeMeta.get("parent_node_token")));
            if (nodeMeta.get("depth") != null) {
                meta.put("depth", nodeMeta.get("depth"));
            }
            if (nodeMeta.get("path") instanceof List<?> pathItems) {
                meta.put("wikiPath", pathItems);
            }
        }
        return meta;
    }

    private String inferCardinality(String condition) {
        if (condition.contains("一对一") || condition.contains("1对1") || condition.contains("1 对 1")) {
            return "1:1";
        }
        if (condition.contains("一对多") || condition.contains("1对多") || condition.contains("1 对多")) {
            return "1:N";
        }
        if (condition.contains("多对多") || condition.contains("N:M")) {
            return "N:M";
        }
        if (condition.contains("多对一") || condition.contains("N:1")) {
            return "N:1";
        }
        return "";
    }

    private Map<String, Object> castStringMap(Map<?, ?> raw) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            if (entry.getKey() != null) {
                result.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        return result;
    }

    private List<String> toStringList(Object value) {
        List<String> result = new ArrayList<>();
        if (value instanceof List<?> items) {
            for (Object item : items) {
                String text = stringValue(item);
                if (!text.isBlank()) {
                    result.add(text);
                }
            }
        }
        return result;
    }

    private void putIfNotBlank(Map<String, Object> target, String key, String value) {
        if (!value.isBlank()) {
            target.put(key, value);
        }
    }

    private String normalizeKey(String key) {
        return key.replace('\\', '/').trim();
    }

    private String stripExtension(String filename) {
        int idx = filename.lastIndexOf('.');
        return idx > 0 ? filename.substring(0, idx) : filename;
    }

    private String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
