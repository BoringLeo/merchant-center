<script setup lang="ts">
import { useNarrowScreen } from '../useNarrowScreen'
import { date } from '../format'
import type { Conversion } from '../models'

defineProps<{ items: Conversion[]; compact?: boolean }>()
const narrow = useNarrowScreen()
const statusNames: Record<string, string> = {
  ACTIVE: '好友', STAFF_DELETED: '客服已删除', CUSTOMER_DELETED: '商家已删除',
  JOINED: '在群', LEFT: '已离群', DISMISSED: '群已解散',
}
function status(row: Conversion) {
  return statusNames[row.relationStatus ?? ''] ?? '未核实'
}
function recipient(row: Conversion) {
  return row.staffName && row.staffName !== row.staff ? row.staffName + ' · ' + row.staff : row.staff
}
</script>

<template>
  <el-table height="100%" :scrollbar-tabindex="0" :data="items" empty-text="此时段内没有符合条件的获客记录" :show-header="!narrow">
    <el-table-column v-if="narrow">
      <template #default="{ row }">
        <div class="record">
          <strong>{{ row.type === 'friend' ? '加好友' : '进群' }} · {{ row.merchantName || row.merchant }}</strong>
          <small v-if="row.merchantName">{{ row.merchant }}</small>
          <small>{{ date(row.at) }}</small>
          <span>{{ row.promoterName || row.promoter }} · {{ row.industryName }} · {{ recipient(row) }}</span>
          <small>当前状态　{{ status(row) }}</small>
          <small v-if="!compact">渠道　{{ row.channel }}</small>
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
      <el-table-column label="类型" width="88">
        <template #default="{ row }">
          <el-tag size="small" :type="row.type === 'friend' ? 'primary' : 'success'">
            {{ row.type === 'friend' ? '加好友' : '进群' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column v-if="!compact" label="当前状态" width="108">
        <template #default="{ row }">{{ status(row) }}</template>
      </el-table-column>
      <el-table-column label="发生时间" width="170">
        <template #default="{ row }">{{ date(row.at) }}</template>
      </el-table-column>
      <el-table-column label="地推员" min-width="100" show-overflow-tooltip>
        <template #default="{ row }">{{ row.promoterName || row.promoter }}</template>
      </el-table-column>
      <el-table-column label="行业" prop="industryName" min-width="100" show-overflow-tooltip />
      <el-table-column label="接待客服" min-width="128" show-overflow-tooltip>
        <template #default="{ row }">{{ recipient(row) }}</template>
      </el-table-column>
      <el-table-column v-if="!compact" label="归属渠道" prop="channel" min-width="155" class-name="mono" show-overflow-tooltip />
      <el-table-column v-if="!compact" label="客户群" min-width="128" class-name="mono" show-overflow-tooltip>
        <template #default="{ row }">{{ row.groupId || '—' }}</template>
      </el-table-column>
    </template>
  </el-table>
</template>
