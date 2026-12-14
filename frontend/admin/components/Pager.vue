<script setup lang="ts">
defineProps<{ offset: number; count: number; hasMore: boolean; busy: boolean }>()
defineEmits<{ move: [offset: number] }>()

const pageSize = 40
const maxOffset = 100000
</script>

<template>
  <div class="foot">
    <span v-if="hasMore && offset + pageSize > maxOffset">已到查询上限，请缩小时间范围</span>
    <span v-else>第 {{ offset / pageSize + 1 }} 页 · {{ count }} 条</span>
    <div>
      <el-button size="small" :disabled="busy || !offset" @click="$emit('move', offset - pageSize)">上一页</el-button>
      <el-button size="small" :disabled="busy || !hasMore || offset + pageSize > maxOffset" @click="$emit('move', offset + pageSize)">下一页</el-button>
    </div>
  </div>
</template>
