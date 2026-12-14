<script setup lang="ts">
import { computed, reactive } from 'vue'
import type { EventFilters, LogRow, Page } from '../models'
import { blankEvents, date, logType, services } from '../format'
import Pager from '../components/Pager.vue'

const props = defineProps<{ data: Page<LogRow>; filters: EventFilters; offset: number; busy: boolean }>()
const emit = defineEmits<{ search: [filters: EventFilters]; detail: [row: LogRow]; move: [offset: number] }>()
const query = reactive({ ...props.filters })
const dirty = computed(() => (Object.keys(query) as (keyof EventFilters)[]).some(key => query[key] !== props.filters[key]))

function reset() {
  Object.assign(query, blankEvents())
  emit('search', { ...query })
}
</script>

<template>
  <section class="panel">
    <form id="searchForm" class="toolbar" @submit.prevent="!busy && emit('search', { ...query })">
      <label>关键词
        <el-input v-model="query.q" name="q" :maxlength="160" clearable placeholder="事件、对象或摘要" />
      </label>
      <label>{{ query.exact ? '事件（精确匹配）' : '事件' }}
        <el-input v-model="query.event" @input="query.exact = ''" name="event" :maxlength="160" clearable placeholder="例如 http.request" />
      </label>
      <label>追踪编号
        <el-input v-model="query.trace" name="trace" :maxlength="160" clearable />
      </label>
      <label>级别
        <el-select v-model="query.level" name="level" placeholder="全部">
          <el-option label="全部" value="" />
          <el-option v-for="level in ['INFO', 'WARN', 'ERROR', 'DEBUG']" :key="level" :value="level" />
        </el-select>
      </label>
      <el-button type="primary" native-type="submit" :disabled="busy">筛选</el-button>
      <el-button id="clear" :disabled="busy" @click="reset">清空</el-button>
    </form>
    <p v-if="dirty" class="pending">筛选条件已更改，点击「筛选」更新结果。</p>
    <el-table :key="JSON.stringify([offset, filters])" height="100%" :scrollbar-tabindex="0" :data="data.items" row-key="id" empty-text="没有符合条件的日志">
      <el-table-column label="发生时间" width="173">
        <template #default="{ row }">{{ date(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="服务" width="128">
        <template #default="{ row }">{{ services[row.service] || row.service }}</template>
      </el-table-column>
      <el-table-column label="级别" width="85">
        <template #default="{ row }">
          <el-tag size="small" :type="logType(row.level)">{{ row.level }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="event" label="事件" class-name="mono" min-width="150" />
      <el-table-column prop="detail" label="摘要" min-width="180" />
      <el-table-column fixed="right" label="操作" width="74">
        <template #default="{ row }">
          <el-button class="event-open" size="small" @click="emit('detail', row)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>
    <Pager :offset="offset" :count="data.items.length" :has-more="data.hasMore" :busy="busy || dirty" @move="emit('move', $event)" />
  </section>
</template>
