<script setup lang="ts">
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { errorMessage, request } from '../api'
import { filterStaff } from '../components/welcomeRules'
import WelcomeDefaults from '../components/WelcomeDefaults.vue'
import WelcomeTemplates from '../components/WelcomeTemplates.vue'
import WelcomeEditor from '../components/WelcomeEditor.vue'
import type { Industry, StaffOption, WelcomeSettings } from '../models'

const props = defineProps<{ items: Industry[]; data: WelcomeSettings; busy: boolean }>()
const emit = defineEmits<{ saved: []; editing: [value: boolean] }>()
const managingTemplates = ref(false)
const templates = shallowRef(props.data.templates)
const staff = shallowRef<StaffOption[]>([])
const loading = ref(false)
const problem = ref('')
const query = ref('')
const page = ref(1)
const limit = 15
const selected = ref<string[]>([])
const code = ref('')
const industry = computed(() => props.items.find(item => item.code === code.value))
const locked = computed(() => loading.value || props.busy)
const editor = shallowRef<{ accounts: string[]; data: WelcomeSettings; items: Industry[] }>()
let pending: AbortController | undefined

async function load() {
  pending?.abort()
  const controller = pending = new AbortController()
  loading.value = true
  problem.value = ''
  selected.value = []
  page.value = 1
  try {
    const options = await request<StaffOption[]>('staff-options', { signal: controller.signal })
    if (!controller.signal.aborted) staff.value = options
  } catch (error) {
    if (!controller.signal.aborted) {
      staff.value = []
      problem.value = errorMessage(error)
    }
  } finally {
    if (!controller.signal.aborted) loading.value = false
  }
}

watch(() => props.data, data => {
  templates.value = data.templates
  void load()
}, { immediate: true })
watch(() => props.items, items => {
  if (!industry.value) code.value = (items.find(item => item.enabled) ?? items[0])?.code ?? ''
}, { immediate: true })
watch(query, () => { selected.value = []; page.value = 1 })
onBeforeUnmount(() => pending?.abort())

const visible = computed(() => filterStaff(staff.value, query.value))
const rows = computed(() => visible.value.slice((page.value - 1) * limit, page.value * limit))
const current = computed(() => rows.value.map(row => row.id))
const count = computed(() => current.value.filter(id => selected.value.includes(id)).length)
const all = computed(() => count.value > 0 && count.value === rows.value.length)
function toggle(ids: string[], checked: boolean) {
  const next = checked ? [...new Set([...selected.value, ...ids])] : selected.value.filter(id => !ids.includes(id))
  if (next.length > 100) return ElMessage.warning('每批最多选择 100 个账号')
  selected.value = next
}

function edit(accounts: string[]) {
  if (locked.value) return
  editor.value = { accounts: [...accounts], items: props.items, data: { ...props.data, templates: templates.value } }
  emit('editing', true)
}
function close(saved: boolean) {
  selected.value = []
  editor.value = undefined
  emit('editing', false)
  if (saved) emit('saved')
}
</script>

<template>
  <WelcomeEditor v-if="editor" v-bind="editor" :staff="staff" :busy="busy"
                 @close="close" />
  <template v-else>
    <section class="panel directory">
      <div class="list-tools">
        <el-input v-model="query" clearable type="search" aria-label="搜索企微客服账号昵称或编号" placeholder="搜索企微客服账号昵称或编号">
          <template #prefix>
            <svg width="16" height="16" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2">
              <circle cx="10" cy="10" r="7"/><path d="m15 15 6 6"/>
            </svg>
          </template>
        </el-input>
        <!-- Directory activation does not indicate whether a member is online. -->
        <el-select model-value="all" aria-label="在线状态" disabled title="尚未接入心跳，暂不支持按在线状态筛选">
          <el-option value="all" :label="'全部状态（' + staff.length + '）'" />
          <el-option value="online" label="在线" disabled />
          <el-option value="offline" label="离线" disabled />
        </el-select>
        <small>在线状态与心跳未接入</small>
        <el-button class="tools-end" :disabled="busy" @click="managingTemplates = true">
          <svg width="16" height="16" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round">
            <path d="M5 3h14v18H5z M8 8h8 M8 12h8 M8 16h5"/>
          </svg>
          话术模板
        </el-button>
        <el-button type="primary" :disabled="locked || !staff.length" @click="edit(selected)">
          <svg width="16" height="16" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.8">
            <path d="M3 4h18v14H8l-5 3z"/>
          </svg>
          批量配置话术{{ selected.length ? '（' + selected.length + '）' : '' }}
        </el-button>
      </div>
      <div v-if="problem" role="alert" class="error">{{ problem }} <button class="link" @click="load">重试</button></div>
      <el-table :key="page" height="100%" :scrollbar-tabindex="0" v-else v-loading="loading" :data="rows" row-key="id" :empty-text="query ? '没有符合条件的客服' : '暂无可用的企微客服账号'">
        <el-table-column width="46" align="center">
          <template #header>
            <el-checkbox aria-label="全选本页" :model-value="all" :indeterminate="count > 0 && !all"
                         :disabled="locked || !rows.length" @change="toggle(current, !all)" />
          </template>
          <template #default="{ row }">
            <el-checkbox :aria-label="'选择 ' + row.name" :model-value="selected.includes(row.id)" :disabled="locked"
                         @change="toggle([row.id], $event === true)" />
          </template>
        </el-table-column>
        <el-table-column label="企微客服账号" min-width="160">
          <template #default="{ row }">
            <b>{{ row.name }}</b>
            <small v-if="row.name !== row.id" class="mono">{{ row.id }}</small>
          </template>
        </el-table-column>
        <el-table-column label="在线状态" min-width="110">
          <template #default><el-tag round size="small" type="info">未接入</el-tag></template>
        </el-table-column>
        <el-table-column label="最近心跳" min-width="120">
          <template #default><span class="muted">—</span></template>
        </el-table-column>
        <el-table-column label="操作" align="right" width="100" fixed="right">
          <template #default="{ row }">
            <button class="link" :disabled="locked" @click="edit([row.id])">配置话术</button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination v-if="visible.length > limit" v-model:current-page="page" :page-size="limit"
                     :total="visible.length" :pager-count="5" layout="total, prev, pager, next" />
    </section>
    <WelcomeTemplates v-if="managingTemplates" :templates="templates" @updated="templates = $event"
                      @close="managingTemplates = false" />
    <details v-if="industry" class="panel defaults">
      <summary>行业默认欢迎设置</summary>
      <div class="row">
        <el-select v-model="code" aria-label="选择行业" filterable :disabled="busy">
          <el-option v-for="item in items" :key="item.code" :value="item.code"
                     :label="item.name + (item.enabled ? '' : '（停用）')" />
        </el-select>
        <WelcomeDefaults :key="industry.code" :item="industry" :busy="busy" @saved="emit('saved')" />
      </div>
      <p>{{ industry.welcomeText || '未设置默认欢迎语' }}</p>
      <small v-if="industry.groupId">目标群 {{ industry.groupId }} · {{ industry.welcomeImage ? '自定义群码图片' : '沿用客户群映射' }}</small>
      <small v-else>未设置目标群，仅发送已配置的文字。</small>
    </details>
  </template>
</template>

<style scoped>
.directory .list-tools .el-select { width: 145px }
.directory .el-button svg { margin-right: 7px }
.directory .el-checkbox { height: 20px; vertical-align: middle }
.directory :deep(.el-checkbox__inner) { border-radius: 50% }
.directory .mono { display: block; margin-top: 2px }
.directory .el-pagination { margin-top: 15px; justify-content: flex-end; flex-wrap: wrap }
.defaults { padding-block: 12px; overflow-wrap: anywhere }
.defaults summary { cursor: pointer; color: var(--mute); font-size: 13px }
.defaults .row { margin: 12px 0; flex-wrap: wrap }
.defaults .el-select { width: min(220px, 100%) }
.defaults p { white-space: pre-wrap; margin-bottom: 6px }
</style>
