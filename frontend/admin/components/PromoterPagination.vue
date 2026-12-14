<script setup lang="ts">
import { num } from '../format'
import type { Page } from './usePromoterPage'

defineProps<{ data: Page<unknown>; busy: boolean; label: string }>()
defineEmits<{ move: [page: number] }>()
const size = 15
</script>

<template>
  <div class="foot">
    <span aria-live="polite">
      <template v-if="data.total">显示第 {{ num((data.page - 1) * size + 1) }}–{{ num((data.page - 1) * size + data.items.length) }} 条，</template>共 {{ num(data.total) }} 条{{ label }}
    </span>
    <el-pagination :current-page="data.page" :page-size="size" :total="data.total" :disabled="busy"
                   background size="small" layout="prev, pager, next" :pager-count="5"
                   prev-text="上一页" next-text="下一页" @current-change="$emit('move', $event)" />
  </div>
</template>
