<script setup lang="ts">
import type { LogRow } from '../models'
import { date, services } from '../format'

defineProps<{ log: LogRow }>()
defineEmits<{ close: []; trace: [trace: string] }>()
</script>

<template>
  <el-dialog :model-value="true" title="事件详情" width="min(640px, 94vw)" @close="$emit('close')">
    <dl class="dialog-data">
      <dt>时间</dt><dd>{{ date(log.createdAt) }}</dd>
      <dt>服务</dt><dd>{{ services[log.service] || log.service }}</dd>
      <dt>级别</dt><dd>{{ log.level }}</dd>
      <dt>事件</dt><dd>{{ log.event }}</dd>
      <dt>追踪编号</dt><dd>{{ log.trace || '—' }}</dd>
      <dt>对象</dt><dd>{{ log.entity || '—' }}</dd>
      <dt>摘要</dt><dd>{{ log.detail || '—' }}</dd>
    </dl>
    <template #footer>
      <el-button v-if="log.trace" id="related" type="primary" @click="$emit('trace', log.trace)">
        查看同一追踪编号的日志
      </el-button>
    </template>
  </el-dialog>
</template>
