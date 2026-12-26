package com.agentsquad.squad.v2;

import com.agentsquad.squad.v2.agent.ReleaseSkillRepository;
import com.agentsquad.squad.v2.config.properties.SkillProperties;
import com.agentsquad.squad.v2.file.FileStorageAdapter;
import com.agentsquad.squad.v2.model.bo.CompiledSkillSpecBO;
import com.agentsquad.squad.v2.service.SkillPackageService;
import com.agentsquad.squad.v2.service.SkillService;
import io.agentscope.core.model.Model;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.harness.agent.HarnessAgent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 技能统一文件存储与 AgentScope 原生技能仓库适配验证
 * <p>
 * 使用纯内存 FileStorageAdapter 验证技能包无需写入服务器本地解压目录，
 * 且能通过 ReleaseSkillRepository 直接接入 HarnessAgent 原生技能加载链路。
 */
class ReleaseSkillRepositoryTest {
    @TempDir
    Path workspace;

    @Test
    void loadsSkillPackageFromFileStorageAndMountsIntoHarnessAgent() throws Exception {
        Map<String, byte[]> objectStore = new ConcurrentHashMap<>();
        FileStorageAdapter memoryStorage = new FileStorageAdapter() {
            @Override
            public void put(String storageKey, InputStream content) throws IOException {
                objectStore.put(storageKey, content.readAllBytes());
            }

            @Override
            public InputStream openStream(String storageKey) throws IOException {
                byte[] bytes = objectStore.get(storageKey);
                if (bytes == null) {
                    throw new IOException("missing: " + storageKey);
                }
                return new ByteArrayInputStream(bytes);
            }

            @Override
            public void delete(String storageKey) {
                objectStore.remove(storageKey);
            }

            @Override
            public boolean exists(String storageKey) {
                return objectStore.containsKey(storageKey);
            }
        };

        SkillPackageService packageService = new SkillPackageService();
        ReflectionTestUtils.setField(packageService, "properties", new SkillProperties());
        ReflectionTestUtils.setField(packageService, "fileStorage", memoryStorage);

        byte[] zipBytes = buildSkillZip(Map.of(
                "order-audit/SKILL.md", """
                        ---
                        name: order-audit
                        title: 订单巡检技能
                        description: 核对订单状态与异常明细
                        ---
                        # 订单巡检
                        请先核对订单状态，再参考 references/checklist.md 输出结论。
                        """,
                "order-audit/references/checklist.md", "1. 检查状态\n2. 检查金额"
        ));

        var parsed = packageService.parsePackage(zipBytes);
        String storageKey = "skills/100001/9001/1/package.zip";
        packageService.putPackage(storageKey, zipBytes, parsed);

        assertThat(objectStore).containsKey(storageKey);
        assertThat(packageService.readDocument(storageKey, null, 32768)).contains("请先核对订单状态");
        assertThat(packageService.readDocument(storageKey, "references/checklist.md", 32768)).contains("检查金额");
        assertThat(packageService.readDocument(storageKey, "references", 32768)).contains("checklist.md");

        SkillService skillService = mock(SkillService.class);
        when(skillService.readFilesByStorageKey(storageKey))
                .thenReturn(packageService.readAllTextFiles(storageKey));

        CompiledSkillSpecBO spec = new CompiledSkillSpecBO();
        spec.setSkillId(9001L);
        spec.setStorageKey(storageKey);
        spec.setSkillCode("order-audit");
        spec.setTitle("订单巡检技能");
        spec.setDescription("核对订单状态与异常明细");
        spec.setEntryFile("SKILL.md");

        ReleaseSkillRepository repository = new ReleaseSkillRepository(100001L, List.of(spec), skillService);
        assertThat(repository.isEmpty()).isFalse();
        assertThat(repository.getAllSkillNames()).containsExactly("order-audit");

        AgentSkill loaded = repository.getSkill("order-audit");
        assertThat(loaded.getName()).isEqualTo("order-audit");
        assertThat(loaded.getDescription()).isEqualTo("核对订单状态与异常明细");
        assertThat(loaded.getSkillContent()).contains("请先核对订单状态");
        assertThat(loaded.getResources()).containsKey("references/checklist.md");

        Model model = mock(Model.class);
        when(model.getModelName()).thenReturn("mock-skill-model");
        try (HarnessAgent agent = HarnessAgent.builder()
                .agentId("skill-mount-test")
                .name("SkillTest")
                .model(model)
                .workspace(workspace)
                .disableMemoryHooks()
                .disableFilesystemTools()
                .disableShellTool()
                .disableWebTools()
                .disableSubagents()
                .disableDefaultWorkspaceSkills()
                .skillRepository(repository)
                .build()) {
            assertThat(agent.getSkillRepositories()).contains(repository);
        }
    }

    private byte[] buildSkillZip(Map<String, String> files) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, String> entry : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }
}
