<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'
import { errorMessage, request } from '../api'
import { date, num } from '../format'
import type { ChannelRow, Page } from '../models'
import { useNarrowScreen } from '../useNarrowScreen'
import Pager from './Pager.vue'

const props = defineProps<{
  metric: 'claims' | 'channels'; label: string; count: number; hours: string; until: string
}>()
defineEmits<{ close: [] }>()
const claims = props.metric === 'claims'
const narrow = useNarrowScreen()
const statuses: Record<string, string> = { READY: '已就绪', CREATING: '创建中', RETRY: '待重试', UNKNOWN: '待确认' }
const data = shallowRef<Page<ChannelRow>>()
const busy = ref(false)
const error = ref('')
const offset = ref(0)
const controller = new AbortController()

async function load(start: number) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  offset.value = start
  data.value = undefined
  try {
    const query = { type: props.metric, hours: props.hours, until: props.until, offset: start }
    data.value = await request<Page<ChannelRow>>('dashboard/details', { query, signal: controller.signal })
  } catch (reason) {
    if (!controller.signal.aborted) error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

onMounted(() => load(0))
onBeforeUnmount(() => controller.abort())
</script>

<template>
  <el-dialog :model-value="true" :title="label + '明细 · ' + num(count) + ' 条'" width="min(1060px, 95vw)" @close="$emit('close')">
    <p class="status-note">{{ date(Date.parse(until) - Number(hours) * 3600000) }} 至 {{ date(until) }}（北京时间）</p>
    <p class="scope-note">{{ claims ? '按领码时间统计，复用同一渠道的不同领码记录分别列出。' : '按渠道创建时间统计，每个渠道只列一次。' }}</p>
    <p v-if="error" role="alert" class="error">
      {{ error }}
      <button class="link" @click="load(offset)">重新加载</button>
    </p>
    <el-skeleton v-else-if="busy" :rows="4" animated />
    <template v-else-if="data">
      <el-table :data="data.items" max-height="56vh" :show-header="!narrow" empty-text="此时段内没有对应记录">
        <el-table-column v-if="narrow">
          <template #default="{ row }">
            <div class="record">
              <strong>{{ row.promoterName || row.promoter }} · {{ row.industryName || row.industry }}</strong>
              <small>{{ date(row.at) }} · {{ statuses[row.status] || row.status }}</small>
              <span>客服　{{ row.staff }}</span>
              <span>渠道　{{ row.channel }}</span>
              <span>客户群　{{ row.groupId || '—' }}</span>
              <small v-if="claims">领码编号　{{ row.request }}</small>
            </div>
          </template>
        </el-table-column>
        <template v-else>
          <el-table-column :label="claims ? '领码时间' : '创建时间'" width="176">
            <template #default="{ row }">{{ date(row.at) }}</template>
          </el-table-column>
          <el-table-column label="地推员" min-width="116">
            <template #default="{ row }">
              <div>{{ row.promoterName || row.promoter }}</div>
              <small v-if="row.promoterName">{{ row.promoter }}</small>
            </template>
          </el-table-column>
          <el-table-column label="行业" min-width="92">
            <template #default="{ row }">{{ row.industryName || row.industry }}</template>
          </el-table-column>
          <el-table-column label="接待客服" prop="staff" min-width="108" class-name="mono" show-overflow-tooltip />
          <el-table-column label="渠道编号" prop="channel" min-width="140" class-name="mono" show-overflow-tooltip />
          <el-table-column label="客户群" prop="groupId" min-width="116" class-name="mono" show-overflow-tooltip />
          <el-table-column label="渠道状态" width="94">
            <template #default="{ row }">{{ statuses[row.status] || row.status }}</template>
          </el-table-column>
          <el-table-column v-if="claims" label="领码编号（脱敏）" prop="request" width="129" class-name="mono" />
        </template>
      </el-table>
      <Pager :offset="offset" :count="data.items.length" :has-more="data.hasMore" :busy="busy" @move="load" />
    </template>
  </el-dialog>
</template>

<style scoped>
.scope-note { margin: 6px 0 14px; color: var(--mute); font-size: 13px }
</style>
