<script setup lang="ts" generic="T extends { enabled: boolean }">
import { computed, ref, watch } from 'vue'

const props = defineProps<{
  items: T[]
  searchBy: (row: T) => string
  placeholder: string
}>()
const keyword = ref('')
const status = ref('')
const current = ref(1)
const pageSize = 15
const filtered = computed(() => {
  const search = keyword.value.trim().toLowerCase()
  return props.items.filter(row =>
    (!status.value || row.enabled === (status.value === 'enabled')) &&
    (!search || props.searchBy(row).toLowerCase().includes(search)),
  )
})
const visible = computed(() => filtered.value.slice((current.value - 1) * pageSize, current.value * pageSize))

watch([keyword, status], () => { current.value = 1 })
watch(filtered, rows => { current.value = Math.max(1, Math.min(current.value, Math.ceil(rows.length / pageSize))) })
</script>

<template>
  <section class="panel">
    <div class="list-tools">
      <el-input v-model="keyword" type="search" :aria-label="placeholder" :placeholder="placeholder" clearable />
      <el-select v-model="status" aria-label="启停状态" placeholder="全部状态">
        <el-option value="" label="全部状态" />
        <el-option value="enabled" label="已启用" />
        <el-option value="disabled" label="已停用" />
      </el-select>
      <button v-if="keyword || status" class="link" @click="keyword = ''; status = ''">重置</button>
      <div class="tools-end"><slot name="tools" /></div>
    </div>
    <slot :page="current" :rows="visible" :filtered="Boolean(keyword || status)" />
    <div class="foot">
      <span>共 {{ filtered.length }} 条</span>
      <el-pagination v-model:current-page="current" size="small" background layout="prev, pager, next"
                     :pager-count="5" :total="filtered.length" :page-size="pageSize" />
    </div>
  </section>
</template>
