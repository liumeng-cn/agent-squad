<script setup lang="ts">
import { ElButton, ElEmpty, ElTableColumn, ElTag } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import { getModelCallOverview } from '../api/monitorApi'
import type { ModelCallDistributionItem, ModelCallOverview, ModelCallRecentItem } from '../model/monitor'
import { callTypeLabels, sceneLabels } from '../model/monitor'
import { formatTime } from '../../agent-studio/model/agentConfigLabels'
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import ConfigCatalogTable from '../../../layouts/management/components/ConfigCatalogTable.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/** 模型调用监控总览：指标卡片、每日趋势、三维分布、消耗排行与最近调用。 */
const access = useManagementStore()
const canQuery = computed(() => access.can('management:monitor:query'))

const overview = ref<ModelCallOverview | null>(null)
const loading = ref(false)
const windowDays = ref(7)

const maxTrend = computed(() => Math.max(1, ...(overview.value?.trend ?? []).map(item => item.callCount)))

function distributionLabel(group: 'provider' | 'callType' | 'scene', name: string): string {
  if (group === 'callType') return callTypeLabels[name as keyof typeof callTypeLabels] ?? name
  if (group === 'scene') return sceneLabels[name as keyof typeof sceneLabels] ?? name
  return name
}

function barWidth(items: ModelCallDistributionItem[], item: ModelCallDistributionItem): string {
  const max = Math.max(1, ...items.map(entry => entry.callCount))
  return `${Math.max(4, Math.round(item.callCount * 100 / max))}%`
}

async function load() {
  loading.value = true
  try {
    overview.value = await getModelCallOverview(windowDays.value)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

function changeWindow(days: number) {
  windowDays.value = days
  void load()
}

onMounted(() => { if (canQuery.value) void load() })
</script>

<template>
  <ManagementShell>
    <section v-if="!canQuery" class="management-card">
      <div class="management-empty">
        <p class="management-empty-title">暂无查询权限</p>
        <p class="management-empty-desc">当前角色尚未授予模型监控查询功能。</p>
      </div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="management-page-heading">
          <div class="management-page-title">模型调用监控</div>
          <div class="management-page-desc">统计窗口内模型调用量、Token 消耗与失败分布，数据来自运行时调用明细。</div>
        </div>
        <div class="studio-toolbar-right">
          <div class="studio-pills" role="group" aria-label="统计窗口">
            <button
              v-for="days in [7, 14, 30]"
              :key="days"
              type="button"
              class="studio-pill"
              :class="{ 'is-active': windowDays === days }"
              @click="changeWindow(days)"
            >近 {{ days }} 天</button>
          </div>
          <ElButton native-type="button" :loading="loading" @click="load">刷新</ElButton>
        </div>
      </div>

      <div v-if="!loading && !overview" class="management-card">
        <ElEmpty description="暂无监控数据" :image-size="68" />
      </div>

      <template v-if="overview">
        <div class="monitor-cards">
          <article v-for="metric in overview.metrics" :key="metric.label" class="management-card monitor-card" :class="`is-${metric.tone}`">
            <div class="monitor-card-label">{{ metric.label }}</div>
            <div class="monitor-card-value">{{ metric.value }}</div>
            <div class="monitor-card-hint">{{ metric.hint }}</div>
          </article>
        </div>

        <section class="management-card monitor-panel">
          <div class="management-card-header">
            <div class="management-card-heading">
              <div class="management-card-title">每日调用趋势</div>
              <div class="management-card-desc">调用次数与 Token 消耗，缺失日期补零</div>
            </div>
          </div>
          <div class="management-card-body">
            <div v-if="!overview.trend.length" class="management-empty is-compact"><p class="management-empty-desc">窗口内暂无调用记录。</p></div>
            <div v-else class="monitor-trend">
              <div v-for="point in overview.trend" :key="point.date" class="monitor-trend-col" :title="`${point.date} · ${point.callCount} 次 · ${point.tokenCount} Token`">
                <div class="monitor-trend-value">{{ point.callCount || '' }}</div>
                <div class="monitor-trend-bar" :style="{ height: `${Math.max(2, Math.round(point.callCount * 100 / maxTrend))}%` }" />
                <div class="monitor-trend-label">{{ point.date }}</div>
              </div>
            </div>
          </div>
        </section>

        <div class="monitor-distributions">
          <section v-for="group in ([
            { key: 'provider', title: '供应商分布', items: overview.providerDistribution },
            { key: 'callType', title: '调用类型分布', items: overview.callTypeDistribution },
            { key: 'scene', title: '场景分布', items: overview.sceneDistribution },
          ] as const)" :key="group.key" class="management-card monitor-panel">
            <div class="management-card-header">
              <div class="management-card-heading"><div class="management-card-title">{{ group.title }}</div></div>
            </div>
            <div class="management-card-body">
              <div v-if="!group.items.length" class="management-empty is-compact"><p class="management-empty-desc">暂无数据。</p></div>
              <div v-for="item in group.items" :key="item.name" class="monitor-distribution-row">
                <div class="monitor-distribution-head">
                  <span :title="item.name">{{ distributionLabel(group.key, item.name) }}</span>
                  <span>{{ item.callCount }} 次</span>
                </div>
                <div class="monitor-distribution-track"><div class="monitor-distribution-fill" :style="{ width: barWidth(group.items, item) }" /></div>
              </div>
            </div>
          </section>
        </div>

        <section class="management-card monitor-panel">
          <div class="management-card-header"><div class="management-card-heading"><div class="management-card-title">模型消耗排行</div></div></div>
          <ConfigCatalogTable :rows="overview.topModels" :loading="loading" empty-text="窗口内暂无模型调用">
            <ElTableColumn prop="modelName" label="模型" min-width="180" show-overflow-tooltip />
            <ElTableColumn prop="provider" label="供应商" min-width="130" show-overflow-tooltip />
            <ElTableColumn prop="callCount" label="调用次数" min-width="110" />
            <ElTableColumn prop="tokenCount" label="Token" min-width="130" />
            <ElTableColumn prop="errorCount" label="失败" min-width="90" />
            <ElTableColumn prop="avgDuration" label="平均耗时 (ms)" min-width="150" />
          </ConfigCatalogTable>
        </section>

        <section class="management-card monitor-panel">
          <div class="management-card-header"><div class="management-card-heading"><div class="management-card-title">最近调用</div></div></div>
          <ConfigCatalogTable :rows="overview.recentCalls" :loading="loading" empty-text="窗口内暂无调用记录">
            <!-- @vue-generic {ModelCallRecentItem} -->
            <ElTableColumn label="时间" min-width="175">
              <template #default="{ row }: { row: ModelCallRecentItem }"><span class="management-cell-nowrap">{{ formatTime(String(row.createTime ? new Date(row.createTime).toISOString() : '')) }}</span></template>
            </ElTableColumn>
            <ElTableColumn prop="modelName" label="模型" min-width="170" show-overflow-tooltip />
            <ElTableColumn prop="provider" label="供应商" min-width="120" show-overflow-tooltip />
            <!-- @vue-generic {ModelCallRecentItem} -->
            <ElTableColumn label="类型 / 场景" min-width="180">
              <template #default="{ row }: { row: ModelCallRecentItem }">
                {{ distributionLabel('callType', row.callType) }} · {{ distributionLabel('scene', row.scene) }}
              </template>
            </ElTableColumn>
            <!-- @vue-generic {ModelCallRecentItem} -->
            <ElTableColumn label="结果" min-width="90">
              <template #default="{ row }: { row: ModelCallRecentItem }">
                <ElTag class="management-tag" size="small" effect="plain" :type="row.status === 'SUCCESS' ? 'success' : 'danger'">
                  {{ row.status === 'SUCCESS' ? '成功' : '失败' }}
                </ElTag>
              </template>
            </ElTableColumn>
            <ElTableColumn prop="totalToken" label="Token" min-width="110" />
            <ElTableColumn prop="duration" label="耗时 (ms)" min-width="120" />
          </ConfigCatalogTable>
        </section>
      </template>
    </template>
  </ManagementShell>
</template>

<style scoped>
/* 全部色值取 design-system 令牌，字号/字重/间距沿用 management.css 的 8/12/16/20 体系 */
.monitor-cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: 16px; }
.monitor-card { padding: 16px 20px; border-top: 3px solid var(--ds-border-2); }
.monitor-card.is-primary { border-top-color: var(--ds-primary); }
.monitor-card.is-success { border-top-color: var(--ds-success); }
.monitor-card.is-warning { border-top-color: var(--ds-warning); }
.monitor-card.is-error { border-top-color: var(--ds-danger); }
.monitor-card-label { font-size: 13px; color: var(--ds-text-secondary); }
.monitor-card-value { margin-top: 6px; font-size: 26px; font-weight: 650; color: var(--ds-text); }
.monitor-card-hint { margin-top: 4px; font-size: 12px; color: var(--ds-text-muted); }
.monitor-panel { margin-top: 16px; }
/* 表格标题与表格同处一张卡片，与趋势/分布面板的卡片头保持一致 */
.monitor-panel .management-table-card { border: 0; border-radius: 0; box-shadow: none; }
.monitor-trend { display: flex; align-items: flex-end; gap: 8px; height: 190px; overflow-x: auto; }
.monitor-trend-col { flex: 1 0 26px; display: flex; flex-direction: column; align-items: center; justify-content: flex-end; height: 100%; min-width: 26px; }
.monitor-trend-value { font-size: 11px; color: var(--ds-text-secondary); margin-bottom: 2px; }
.monitor-trend-bar { width: 100%; max-width: 34px; border-radius: var(--ds-radius-sm) var(--ds-radius-sm) 0 0; background: linear-gradient(180deg, var(--ds-primary), var(--ds-primary-border)); transition: height .2s ease; }
.monitor-trend-label { margin-top: 6px; font-size: 11px; color: var(--ds-text-muted); white-space: nowrap; }
.monitor-distributions { display: grid; grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); gap: 16px; margin-top: 16px; }
.monitor-distributions .monitor-panel { margin-top: 0; }
.monitor-distribution-row + .monitor-distribution-row { margin-top: 12px; }
.monitor-distribution-head { display: flex; justify-content: space-between; gap: 8px; font-size: 12px; color: var(--ds-text-body); }
.monitor-distribution-track { margin-top: 6px; height: 6px; border-radius: var(--ds-radius-sm); background: var(--ds-surface-hover); overflow: hidden; }
.monitor-distribution-fill { height: 100%; border-radius: var(--ds-radius-sm); background: var(--ds-primary); }
</style>
