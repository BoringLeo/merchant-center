<script setup lang="ts">
import { computed } from 'vue'
import { date, logType, num, services } from '../format'
import type { Dashboard, LogRow } from '../models'

const props = defineProps<{ data: Dashboard; hours: number; service: string; canInspect: boolean }>()
defineEmits<{ logs: []; detail: [row: LogRow] }>()

const traffic = { requests: '已记录 HTTP 请求', events: '日志事件', errors: '警告及错误' }
const end = computed(() => Date.parse(props.data.asOf))
const start = computed(() => end.value - props.hours * 3600000)
const bars = computed(() => {
  const values = props.data.trend
  const max = Math.max(1, ...values)
  const step = (end.value - start.value) / Math.max(1, values.length)
  return values.map((value, index) => {
    const begin = start.value + index * step
    return {
      label: date(begin) + ' 至 ' + date(begin + step) + '，' + num(value) + ' 条事件',
      height: Math.round(value * 100 / max) + '%',
      zero: !value,
    }
  })
})
</script>

<template>
  <div class="smallgrid">
    <div v-for="(label, key) in traffic" :key="key" class="smallcard">
      <span>{{ label }}</span>
      <strong>{{ num(data.traffic[key]) }}</strong>
    </div>
  </div>
  <div class="overviewgrid">
    <section class="panel">
      <div class="panelhead"><h2>事件走势</h2><small>{{ services[service] }}</small></div>
      <div class="trend">
        <div v-for="(bar, index) in bars" :key="index" class="track" :title="bar.label" :aria-label="bar.label">
          <div class="bar" :class="{ zero: bar.zero }" :style="{ height: bar.height }"></div>
        </div>
      </div>
      <div class="axis"><span>{{ date(start) }}</span><span>{{ date(end) }}</span></div>
    </section>
    <section class="panel">
      <div class="panelhead"><h2>服务事件</h2></div>
      <div class="service-list">
        <div v-for="row in data.services" :key="row.name">
          <b>{{ services[row.name] || row.name }}</b>
          <span>{{ num(row.events) }} 条事件 · {{ num(row.errors) }} 条异常</span>
        </div>
      </div>
    </section>
  </div>
  <section class="panel">
    <div class="panelhead"><h2>最近异常</h2><button v-if="canInspect" class="link" @click="$emit('logs')">查看日志 →</button></div>
    <div class="faults">
      <button v-for="row in data.exceptions" :key="row.id" class="event-open" :disabled="!canInspect" @click="$emit('detail', row)">
        <el-tag size="small" :type="logType(row.level)">{{ row.level }}</el-tag>
        <b class="mono">{{ row.event }}</b>
        <small>{{ date(row.createdAt) }}</small>
      </button>
      <p v-if="!data.exceptions.length" class="empty">所选范围没有警告或错误</p>
    </div>
  </section>
</template>
