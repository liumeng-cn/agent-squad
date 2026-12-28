package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.model.dto.KnowledgeDocSaveDTO;
import com.agentsquad.squad.v2.model.dto.KnowledgeSourceImportDTO;
import com.agentsquad.squad.v2.model.vo.KnowledgeDocVO;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 知识来源导入
 * <p>
 * 把文件或网页转换为文档正文，交给文档服务落库并自动提交索引，不负责切片和向量化。
 */
@Service
public class KnowledgeIngestionService {
    private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");

    @Resource
    private KnowledgeDocService docService;

    @Resource
    private KnowledgeIndexService indexService;

    /**
     * 导入本地文件
     */
    public KnowledgeDocVO importFile(long knowledgeId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "上传文件为空");
        }
        String filename = file.getOriginalFilename() == null ? "未命名文档" : file.getOriginalFilename();
        String content = readFile(filename, file);
        return createAndIndex(knowledgeId, filename, content, "TEXT");
    }

    /**
     * 导入网页内容
     */
    public KnowledgeDocVO importUrl(KnowledgeSourceImportDTO request) {
        URI uri = parseUri(request.getUrl());
        String content = fetchPage(uri);
        String name = request.getName() == null || request.getName().isBlank()
                ? uri.getHost() : request.getName().trim();
        return createAndIndex(request.getKnowledgeId(), name, content, "URL");
    }

    private KnowledgeDocVO createAndIndex(long knowledgeId, String name, String content, String docType) {
        if (content.isBlank()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "来源未提取到正文");
        }
        KnowledgeDocSaveDTO request = new KnowledgeDocSaveDTO();
        request.setKnowledgeId(knowledgeId);
        request.setName(name);
        request.setDocType(com.agentsquad.squad.v2.enums.KnowledgeDocType.TEXT);
        request.setContent(content);
        KnowledgeDocVO doc = docService.create(request);
        indexService.submit(Long.parseLong(doc.getDocId()), false);
        return doc;
    }

    private String readFile(String filename, MultipartFile file) {
        try {
            byte[] bytes = file.getBytes();
            String lower = filename.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".docx")) {
                return readDocx(bytes);
            }
            String text = new String(bytes, StandardCharsets.UTF_8);
            return lower.endsWith(".html") || lower.endsWith(".htm") ? stripHtml(text) : text;
        } catch (IOException exception) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "文件读取失败");
        }
    }

    private String readDocx(byte[] bytes) throws IOException {
        StringBuilder xml = new StringBuilder();
        try (ZipInputStream input = new ZipInputStream(new java.io.ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                if ("word/document.xml".equals(entry.getName())) {
                    xml.append(new String(input.readAllBytes(), StandardCharsets.UTF_8));
                    break;
                }
            }
        }
        if (xml.isEmpty()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "DOCX 中没有正文");
        }
        return stripHtml(xml.toString().replaceAll("</w:p>", "\n"));
    }

    private URI parseUri(String value) {
        try {
            URI uri = URI.create(value.trim());
            if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) {
                throw new IllegalArgumentException();
            }
            return uri;
        } catch (RuntimeException exception) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "网址必须是 http 或 https 地址");
        }
    }

    private String fetchPage(URI uri) {
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "AgentSquad-KnowledgeImporter/1.0").GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "网页返回状态异常：" + response.statusCode());
            }
            return stripHtml(response.body());
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "网页抓取失败");
        }
    }

    private String stripHtml(String value) {
        return HTML_TAG.matcher(value.replaceAll("(?is)<script.*?</script>|<style.*?</style>", " "))
                .replaceAll(" ").replaceAll("&nbsp;", " ").replaceAll("\\s+", " ").trim();
    }
}
