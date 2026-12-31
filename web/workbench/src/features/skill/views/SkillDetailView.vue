<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElButton, ElForm, ElFormItem, ElInput, ElSelect, ElOption, ElTabPane, ElTabs, ElTag, ElMessage } from 'element-plus'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'
import SafeMarkdown from '../../../shared/components/SafeMarkdown.vue'
import { useManagementStore } from '../../iam/stores/management'
import { useTenantFilter } from '../../../layouts/management/composables/useTenantFilter'
import {
  deleteSkill, disableSkill, enableSkill, getSkill, getSkillDocumentById, installSkill, saveSkill,
} from '../api/skillApi'
import type { Skill } from '../model/skill'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'

/**
 * 技能包安装与详情页
 *
 * 统一采用独立详情页完成安装、展示信息编辑、覆盖升级、启停与 SKILL.md 文档预览；
 * 普通企业查看全局共享（tenantId = 0）技能时自动呈现只读态。
 */
const route = useRoute()
const router = useRouter()
const access = useManagementStore()
const { tenantOptions, canFilterTenant, tenantNameOf, isReadOnlyGlobal, loadTenants } = useTenantFilter()

const skillId = computed(() => String(route.params.id ?? ''))
const isInstall = computed(() => route.name === 'management-skill-install' || skillId.value === 'install')

const loading = ref(false)
const saving = ref(false)
const uploading = ref(false)
const docLoading = ref(false)
const activeTab = ref<'basic' | 'doc'>('basic')

const skill = ref<Skill | null>(null)
const docContent = ref('')
const docLoaded = ref(false)

const form = ref({ title: '', description: '', tags: '' })
const uploadFile = ref<File | null>(null)
const installTenantId = ref('0')
const installTags = ref('')

const canEdit = computed(() => {
  if (isInstall.value) return access.can('management:skill:edit')
  return Boolean(skill.value) && access.can('management:skill:edit') && !isReadOnlyGlobal(skill.value?.tenantId)
})
const canPublish = computed(() =>
  Boolean(skill.value) && access.can('management:skill:publish') && !isReadOnlyGlobal(skill.value?.tenantId))

function syncForm(item: Skill) {
  form.value = { title: item.title, description: item.description, tags: item.tags }
}

async function loadDetail() {
  if (isInstall.value || !skillId.value) return
  loading.value = true
  try {
    const data = await getSkill(skillId.value)
    skill.value = data
    syncForm(data)
    docLoaded.value = false
    docContent.value = ''
    if (activeTab.value === 'doc') {
      await loadDocument()
    }
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '技能详情加载失败')
  } finally {
    loading.value = false
  }
}

async function loadDocument() {
  if (!skill.value) return
  docLoading.value = true
  try {
    docContent.value = await getSkillDocumentById(skill.value.skillId)
    docLoaded.value = true
  } catch (error) {
    docContent.value = ''
    ElMessage.error(error instanceof Error ? error.message : '技能文档加载失败')
  } finally {
    docLoading.value = false
  }
}

function onTabChange(tab: string | number) {
  if (tab === 'doc' && !docLoaded.value && skill.value) {
    void loadDocument()
  }
}

function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  uploadFile.value = input.files?.[0] ?? null
}

async function submitInstall() {
  if (!uploadFile.value) {
    ElMessage.warning('请先选择 .zip 技能包')
    return
  }
  uploading.value = true
  try {
    const targetTenant = canFilterTenant.value ? installTenantId.value : undefined
    const installed = await installSkill(uploadFile.value, installTags.value.trim() || undefined, targetTenant)
    ElMessage.success('技能包已安装')
    await router.replace(`/management/skills/${installed.skillId}`)
    skill.value = installed
    syncForm(installed)
    docLoaded.value = false
    uploadFile.value = null
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '技能包安装失败')
  } finally {
    uploading.value = false
  }
}

async function submitUpgrade() {
  if (!skill.value || !uploadFile.value) {
    ElMessage.warning('请选择新的 .zip 技能包')
    return
  }
  uploading.value = true
  try {
    const updated = await installSkill(
      uploadFile.value,
      form.value.tags.trim() || undefined,
      canFilterTenant.value ? skill.value.tenantId : undefined,
    )
    skill.value = updated
    syncForm(updated)
    docLoaded.value = false
    uploadFile.value = null
    ElMessage.success('技能包已升级')
    if (activeTab.value === 'doc') await loadDocument()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '技能包升级失败')
  } finally {
    uploading.value = false
  }
}

async function submitSave() {
  if (!skill.value || !form.value.title.trim()) {
    ElMessage.warning('请输入技能标题')
    return
  }
  saving.value = true
  try {
    const updated = await saveSkill(skill.value.skillId, {
      revision: skill.value.revision,
      title: form.value.title.trim(),
      description: form.value.description.trim(),
      tags: form.value.tags.trim(),
    })
    skill.value = updated
    syncForm(updated)
    ElMessage.success('技能信息已保存')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function toggleEnabled() {
  if (!skill.value) return
  const nextEnable = !skill.value.enabled
  if (!nextEnable && !(await confirmManagement(`确认停用技能「${skill.value.title}」吗？`, { danger: true, confirmText: '停用' }))) return
  try {
    const updated = nextEnable
      ? await enableSkill(skill.value.skillId, skill.value.revision)
      : await disableSkill(skill.value.skillId, skill.value.revision)
    skill.value = updated
    ElMessage.success(nextEnable ? '技能已启用' : '技能已停用')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '状态切换失败')
  }
}

async function removeCurrent() {
  if (!skill.value) return
  if (!(await confirmManagement(`确认删除技能「${skill.value.title}」吗？`, { danger: true, confirmText: '删除' }))) return
  try {
    await deleteSkill(skill.value.skillId, skill.value.revision)
    ElMessage.success('技能已删除')
    await router.push('/management/skills')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '删除失败')
  }
}

onMounted(async () => {
  await loadTenants()
  if (!isInstall.value) {
    await loadDetail()
  }
})
</script>

<template>
  <ManagementShell section="skills" :title="isInstall ? '安装技能包' : (skill?.title || '技能详情')">
    <div class="mgmt-page">
      <div class="mgmt-header">
        <div class="mgmt-header-main">
          <div class="mgmt-title-row">
            <ElButton text @click="router.push('/management/skills')">← 返回列表</ElButton>
            <h1>{{ isInstall ? '安装技能包' : (skill?.title || '技能详情') }}</h1>
            <ElTag v-if="skill" size="small" :type="skill.tenantId === '0' ? 'warning' : 'info'">
              {{ tenantNameOf(skill.tenantId) }}
            </ElTag>
            <ElTag v-if="skill" size="small" :type="skill.enabled ? 'success' : 'info'">
              {{ skill.enabled ? '已启用' : '已停用' }}
            </ElTag>
            <ElTag v-if="skill && isReadOnlyGlobal(skill.tenantId)" size="small" type="warning">只读</ElTag>
          </div>
          <p v-if="skill" class="mgmt-subtitle">
            编码：{{ skill.skillCode }} · 包名：{{ skill.packageName || skill.skillCode }} · 文件数：{{ skill.fileCount }}
          </p>
        </div>
        <div v-if="skill && !isInstall" class="mgmt-header-actions">
          <ElButton v-if="canPublish" @click="toggleEnabled">
            {{ skill.enabled ? '停用' : '启用' }}
          </ElButton>
          <ElButton v-if="canPublish" type="danger" plain @click="removeCurrent">删除</ElButton>
          <ElButton v-if="canEdit" type="primary" :loading="saving" @click="submitSave">保存信息</ElButton>
        </div>
      </div>

      <section v-if="isInstall" class="mgmt-card-panel">
        <ElForm label-position="top" style="max-width: 640px">
          <ElFormItem v-if="canFilterTenant" label="所属范围">
            <ElSelect v-model="installTenantId" style="width: 100%">
              <ElOption v-for="item in tenantOptions" :key="item.tenantId" :label="item.tenantName" :value="item.tenantId" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="技能包文件（.zip，需包含 SKILL.md）" required>
            <input type="file" accept=".zip" @change="onFileChange" />
          </ElFormItem>
          <ElFormItem label="标签（逗号分隔，可选）">
            <ElInput v-model="installTags" placeholder="例如：办公,分析,审核" />
          </ElFormItem>
          <ElButton type="primary" :loading="uploading" @click="submitInstall">上传并安装</ElButton>
        </ElForm>
      </section>

      <section v-else-if="loading" class="mgmt-card-panel">加载中…</section>

      <section v-else-if="skill" class="mgmt-card-panel">
        <ElTabs v-model="activeTab" @tab-change="onTabChange">
          <ElTabPane label="基础信息与升级" name="basic">
            <ElForm label-position="top" :disabled="!canEdit" style="max-width: 720px; margin-top: 12px">
              <ElFormItem label="技能编码（系统生成）">
                <ElInput :model-value="skill.skillCode" disabled />
              </ElFormItem>
              <ElFormItem label="包名标识（来自 SKILL.md）">
                <ElInput :model-value="skill.packageName || skill.skillCode" disabled />
              </ElFormItem>
              <ElFormItem label="技能标题" required>
                <ElInput v-model="form.title" maxlength="255" />
              </ElFormItem>
              <ElFormItem label="技能描述">
                <ElInput v-model="form.description" type="textarea" :rows="4" maxlength="1000" />
              </ElFormItem>
              <ElFormItem label="标签（逗号分隔）">
                <ElInput v-model="form.tags" maxlength="500" />
              </ElFormItem>
            </ElForm>

            <div v-if="canEdit" style="margin-top: 24px; padding-top: 16px; border-top: 1px solid var(--el-border-color-lighter)">
              <h3 style="margin: 0 0 12px">覆盖升级技能包</h3>
              <div style="display: flex; align-items: center; gap: 12px; flex-wrap: wrap">
                <input type="file" accept=".zip" @change="onFileChange" />
                <ElButton type="primary" plain :loading="uploading" @click="submitUpgrade">上传新包升级</ElButton>
              </div>
            </div>
          </ElTabPane>

          <ElTabPane label="SKILL.md 文档预览" name="doc">
            <div v-if="docLoading" style="padding: 24px 0">文档加载中…</div>
            <div v-else-if="docContent" style="padding: 12px 0">
              <SafeMarkdown :text="docContent" :streaming="false" />
            </div>
            <div v-else style="padding: 24px 0; color: var(--el-text-color-secondary)">暂无可预览的文档内容</div>
          </ElTabPane>
        </ElTabs>
      </section>
    </div>
  </ManagementShell>
</template>
