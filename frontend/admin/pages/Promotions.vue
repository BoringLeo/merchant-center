<script setup lang="ts">
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Link } from '@element-plus/icons-vue'
import { errorMessage, request } from '../api'
import type { Industry, StaffOption } from '../models'
import type { Promotion } from '../promotions'
import { useNarrowScreen } from '../useNarrowScreen'
import PromotionEditor from '../components/PromotionEditor.vue'

const props = defineProps<{ items: Promotion[]; industries: Industry[]; busy: boolean }>()
const emit = defineEmits<{ saved: [] }>()
const narrow = useNarrowScreen()
const industry = ref('')
const page = ref(1)
const pageSize = 15
const byCode = computed(() => new Map(props.industries.map(row => [row.code, row])))
const filtered = computed(() => industry.value ? props.items.filter(row => row.industryCode === industry.value) : props.items)
const rows = computed(() => filtered.value.slice((page.value - 1) * pageSize, page.value * pageSize))
watch(industry, () => { page.value = 1 })
watch(byCode, values => { if (!values.has(industry.value)) industry.value = '' })
watch(filtered, list => { page.value = Math.max(1, Math.min(page.value, Math.ceil(list.length / pageSize))) })

const staff = shallowRef<StaffOption[]>([])
const staffNames = computed(() => new Map(staff.value.map(person => [person.id, person.name])))
const loadingStaff = ref(false)
const staffError = ref('')
let directoryRequest: AbortController | undefined

async function loadStaff() {
  directoryRequest?.abort()
  directoryRequest = new AbortController()
  const { signal } = directoryRequest
  loadingStaff.value = true
  staffError.value = ''
  try {
    const options = await request<StaffOption[]>('staff-options', { signal })
    if (!Array.isArray(options) || options.some(person => !person?.id || !person.name)) {
      throw new Error('客服名单格式异常')
    }
    if (!signal.aborted) staff.value = options
  } catch (reason) {
    if (!signal.aborted) {
      staff.value = []
      staffError.value = '客服名单加载失败。' + errorMessage(reason)
    }
  } finally {
    if (!signal.aborted) loadingStaff.value = false
  }
}

watch(() => props.items, loadStaff, { immediate: true })
onBeforeUnmount(() => directoryRequest?.abort())

function staffSummary(ids: string[]) {
  return ids.map(id => staffNames.value.get(id) || id).join('、')
}

const editing = shallowRef<Promotion>()
const dialog = ref(false)
const updating = ref(false)
const locked = computed(() => props.busy || updating.value || dialog.value)
function edit(row?: Promotion) {
  if (locked.value) return
  editing.value = row
  dialog.value = true
}

function saved(code: string) {
  dialog.value = false
  if (!editing.value && industry.value) industry.value = code
  emit('saved')
}

async function change(row: Promotion, action: 'default' | 'delete') {
  if (locked.value) return
  const remove = action === 'delete'
  if (remove && row.isDefault && props.items.some(item => item.industryCode === row.industryCode && item.id !== row.id)) {
    ElMessage.warning('请先将该行业的其他配置设为默认，再删除此配置。')
    return
  }
  const name = byCode.value.get(row.industryCode)?.name ?? row.industryCode
  const effect = remove
    ? row.isDefault ? '此为「' + name + '」唯一的推广码配置。删除后，该行业将暂停领码。历史数据保留。'
      : '删除后，该行业的默认推广码配置不变。历史数据保留。'
    : '「' + name + '」下次领码将使用此配置的企微账号和推广话术。历史业绩不变。'
  const button = remove ? '确认删除' : '设为默认'
  updating.value = true
  try {
    await ElMessageBox.confirm(effect, remove ? '删除 ' + row.code + '？' : '将 ' + row.code + ' 设为默认？', {
      type: 'warning', confirmButtonText: button, cancelButtonText: '取消', closeOnClickModal: false,
    })
  } catch {
    updating.value = false
    return
  }
  try {
    await request('promotions/' + encodeURIComponent(row.id) + (remove ? '' : '/default'), {
      method: remove ? 'DELETE' : 'PATCH', body: { version: row.version },
    })
    ElMessage.success(remove ? '推广码配置已删除' : '已切换推广码配置')
    emit('saved')
  } catch (reason) {
    ElMessage.error(errorMessage(reason))
  } finally {
    updating.value = false
  }
}
</script>

<template>
  <section class="panel" aria-label="推广码配置">
    <div class="list-tools">
      <el-select v-model="industry" class="industry-filter" filterable aria-label="筛选行业" placeholder="全部行业">
        <el-option label="全部行业" value="" />
        <el-option v-for="item in industries" :key="item.code" :label="item.name" :value="item.code" />
      </el-select>
      <div class="tools-end">
        <el-button id="addPromotion" type="primary" :icon="Link" :disabled="locked || !industries.length" @click="edit()">
          新建推广码配置
        </el-button>
      </div>
    </div>
    <p v-if="staffError && !dialog" class="error" role="alert">
      {{ staffError }} <button class="link" :disabled="loadingStaff" @click="loadStaff">重试</button>
    </p>
    <el-table :key="page" height="100%" :scrollbar-tabindex="0" :data="rows" row-key="id" :show-header="!narrow" :empty-text="industries.length
      ? '暂无推广码配置' : '请先在「行业管理」中新建行业'">
      <el-table-column v-if="narrow">
        <template #default="{ row }">
          <div class="record">
            <strong>{{ row.code }} · {{ byCode.get(row.industryCode)?.name || row.industryCode }}</strong>
            <span>已绑 {{ row.staffIds.length }} 个账号　{{ staffSummary(row.staffIds) }}</span>
            <span>累计加企微　{{ row.friends }} 人</span>
            <details>
              <summary>推广话术</summary>
              <p>{{ row.pitch }}</p>
            </details>
            <div class="row">
              <button class="link edit" :disabled="locked" :data-code="row.code" @click="edit(row)">编辑</button>
              <button v-if="!row.isDefault" class="link" :disabled="locked" @click="change(row, 'default')">设为默认</button>
              <button class="link danger" :disabled="locked" @click="change(row, 'delete')">删除</button>
            </div>
          </div>
        </template>
      </el-table-column>
      <template v-else>
        <el-table-column label="推广码编号" min-width="123">
          <template #default="{ row }">
            <div class="mono number">{{ row.code }}</div>
            <button v-if="!row.isDefault" class="link default" :disabled="locked" @click="change(row, 'default')">设为默认</button>
          </template>
        </el-table-column>
        <el-table-column label="绑定行业" min-width="110">
          <template #default="{ row }">
            <el-tag :type="byCode.get(row.industryCode)?.enabled ? 'primary' : 'info'" size="small" round>
              <span class="truncate">{{ byCode.get(row.industryCode)?.name || row.industryCode }}</span>
            </el-tag>
            <small v-if="!byCode.get(row.industryCode)?.enabled" class="disabled-note">已停用</small>
          </template>
        </el-table-column>
        <el-table-column label="绑定企微账号" min-width="208">
          <template #default="{ row }">
            <div class="identity">
              <el-tag type="info" size="small" round>已绑 {{ row.staffIds.length }} 个账号</el-tag>
              <el-tooltip :content="staffSummary(row.staffIds)" placement="top" :show-after="300">
                <span class="truncate">{{ staffSummary(row.staffIds) }}</span>
              </el-tooltip>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="pitch" label="推广话术" min-width="184" show-overflow-tooltip />
        <el-table-column label="累计加企微" width="102">
          <template #default="{ row }"><strong>{{ row.friends }}</strong> 人</template>
        </el-table-column>
        <el-table-column label="操作" width="100" align="right">
          <template #default="{ row }">
            <button class="link edit" :disabled="locked" :data-code="row.code" @click="edit(row)">编辑</button>
            <button class="link danger" :disabled="locked" @click="change(row, 'delete')">删除</button>
          </template>
        </el-table-column>
      </template>
    </el-table>
    <div class="foot">
      <span>共 {{ filtered.length }} 条</span>
      <el-pagination v-model:current-page="page" size="small" background layout="prev, pager, next"
                     :pager-count="5" :total="filtered.length" :page-size="pageSize" />
    </div>
  </section>
  <PromotionEditor v-if="dialog" :item="editing" :industry="industry" :by-code="byCode"
                   :staff="staff" :staff-names="staffNames" :loading-staff="loadingStaff" :staff-error="staffError"
                   :busy="busy" @reload="loadStaff" @cancel="dialog = false" @saved="saved" />
</template>

<style scoped>
.list-tools .industry-filter { width: min(156px, 100%) }
.number { font-weight: 600; margin-bottom: 3px }
.default { font-size: 12px; padding-block: 0 }
.disabled-note { display: block }
.el-tag { max-width: 100%; flex-shrink: 0 }
.el-tag :deep(.el-tag__content) { min-width: 0 }
.el-tag .truncate { display: block }
.edit { margin-right: 12px }
</style>
