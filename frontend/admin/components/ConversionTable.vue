<script setup lang="ts">
import { useNarrowScreen } from '../useNarrowScreen'
import { date } from '../format'
import type { Conversion } from '../models'

defineProps<{ items: Conversion[]; compact?: boolean; history?: boolean }>()
const narrow = useNarrowScreen()
const actions: Record<string, string> = {
  ADD: '添加好友', STAFF_DELETED: '客服删除商家', CUSTOMER_DELETED: '商家删除客服',
  JOIN: '入群', LEFT: '离群或被移出', DISMISSED: '群解散',
}
const sources: Record<string, string> = { CALLBACK: '企微回调', SNAPSHOT: '群成员核对', MIGRATION: '存量迁移' }
function action(row: Conversion) {
  if (row.actionType) return actions[row.actionType] ?? '未核实'
  return row.type === 'friend' ? '有效好友' : '在群'
}
function tagType(row: Conversion) {
  if (row.actionType && !['ADD', 'JOIN'].includes(row.actionType)) return 'warning'
  return row.type === 'friend' ? 'primary' : 'success'
}
function channel(row: Conversion) {
  if (row.channel) return row.channel
  return row.actionType === 'ADD' && row.sourceType === 'CALLBACK' ? '未带渠道' : '未核实'
}
function recipient(row: Conversion) {
  if (!row.staff) return '未核实'
  return row.staffName && row.staffName !== row.staff ? row.staffName + ' · ' + row.staff : row.staff
}
</script>

<template>
  <el-table height="100%" :scrollbar-tabindex="0" :data="items" empty-text="此时段内没有符合条件的获客记录" :show-header="!narrow">
    <el-table-column v-if="narrow">
      <template #default="{ row }">
        <div class="record">
          <strong>{{ action(row) }} · {{ row.merchantName || row.merchant }}</strong>
          <small v-if="row.merchantName">{{ row.merchant }}</small>
          <small>{{ date(row.at) }}</small>
          <span>{{ row.promoterName || row.promoter || '地推员未核实' }} · {{ row.industryName || row.industry || '行业未核实' }} · {{ recipient(row) }}</span>
          <small v-if="history">记录来源　{{ sources[row.sourceType] || '未核实' }}</small>
          <small v-if="!compact">渠道　{{ channel(row) }}</small>
          <small v-if="!compact && row.groupId">客户群　{{ row.groupId }}</small>
        </div>
      </template>
    </el-table-column>
    <template v-else>
      <el-table-column label="商家名称 / 脱敏编号" min-width="148">
        <template #default="{ row }">
          <div v-if="row.merchantName">{{ row.merchantName }}</div>
          <span class="mono" :class="{ muted: row.merchantName }">{{ row.merchant }}</span>
        </template>
      </el-table-column>
      <el-table-column :label="history ? '变更类型' : '当前状态'" :width="history ? 128 : 96">
        <template #default="{ row }">
          <el-tag size="small" :type="tagType(row)">
            {{ action(row) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column v-if="history" label="记录来源" width="108">
        <template #default="{ row }">{{ sources[row.sourceType] || '未核实' }}</template>
      </el-table-column>
      <el-table-column :label="history ? '变更时间' : '添加 / 入群时间'" width="176">
        <template #default="{ row }">{{ date(row.at) }}</template>
      </el-table-column>
      <el-table-column label="地推员" min-width="100" show-overflow-tooltip>
        <template #default="{ row }">{{ row.promoterName || row.promoter || '未核实' }}</template>
      </el-table-column>
      <el-table-column label="行业" min-width="100" show-overflow-tooltip>
        <template #default="{ row }">{{ row.industryName || row.industry || '未核实' }}</template>
      </el-table-column>
      <el-table-column label="接待客服" min-width="128" show-overflow-tooltip>
        <template #default="{ row }">{{ recipient(row) }}</template>
      </el-table-column>
      <el-table-column v-if="!compact" label="归属渠道" min-width="155" class-name="mono" show-overflow-tooltip>
        <template #default="{ row }">{{ channel(row) }}</template>
      </el-table-column>
      <el-table-column v-if="!compact" label="客户群" min-width="128" class-name="mono" show-overflow-tooltip>
        <template #default="{ row }">{{ row.groupId || '—' }}</template>
      </el-table-column>
    </template>
  </el-table>
</template>
