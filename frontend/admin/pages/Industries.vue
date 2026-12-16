<script setup lang="ts">
import { computed, nextTick, ref, shallowRef, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ForkSpoon, Handbag, House, MagicStick, Plus, Reading, Shop, ShoppingBag, Suitcase, Trophy } from '@element-plus/icons-vue'
import type { Industry } from '../models'
import { request, errorMessage } from '../api'
import { boundStaffCount, industryFields, industryIssues, type IndustryForm } from '../promotions'
import { useNarrowScreen } from '../useNarrowScreen'
import IndustryField from '../components/IndustryField.vue'
import AccountList from '../components/AccountList.vue'

const props = defineProps<{ items: Industry[]; busy: boolean }>()
const emit = defineEmits<{ saved: [] }>()
const narrow = useNarrowScreen()
const original = shallowRef<Industry>()
const draft = ref<IndustryForm>()
const saving = ref(false)
const error = ref('')
const checked = ref(false)
const form = ref<HTMLFormElement>()
watch(draft, () => { error.value = '' }, { deep: true })
const initial = ref('')
const fields = computed(() => draft.value && industryFields(draft.value))
const changed = computed(() => initial.value !== JSON.stringify(fields.value))
const inactive = computed(() => props.busy || saving.value)
const codeLockReason = computed(() => original.value
  ? original.value.codeLockReason ?? '请更新后台服务后再修改行业编码。' : '')
const issues = computed(() => checked.value && fields.value
  ? industryIssues(fields.value, props.items.map(row => row.code), original.value?.code) : {})

function industryIcon(code: string) {
  switch (code.replace(/^IND-/, '')) {
    case 'FOOD': return ForkSpoon
    case 'BEAUTY': return MagicStick
    case 'LEISURE': return Trophy
    case 'FASHION': return Handbag
    case 'HOME': return House
    case 'SERVICE':
    case 'LIFE': return Suitcase
    case 'RETAIL': return ShoppingBag
    case 'EDU': return Reading
    default: return Shop
  }
}

function searchBy(row: Industry) {
  return row.name + ' ' + row.code
}

function edit(item?: Industry) {
  checked.value = false
  original.value = item
  draft.value = item ? industryFields(item) : { code: '', name: '', enabled: true }
  initial.value = JSON.stringify(fields.value)
  error.value = ''
}

async function confirm(message: string, title: string, button: string) {
  try {
    await ElMessageBox.confirm(message, title, {
      type: 'warning', confirmButtonText: button, cancelButtonText: '取消', closeOnClickModal: false,
    })
    return true
  } catch {
    return false
  }
}

async function cancel() {
  if (saving.value) return
  if (changed.value && !(await confirm('当前修改尚未保存。', '放弃修改？', '放弃修改'))) return
  draft.value = undefined
}

async function persist(item: IndustryForm, previous?: Industry) {
  if (inactive.value) return
  saving.value = true
  error.value = ''
  try {
    if (previous) {
      if (item.enabled !== previous.enabled) {
        const action = item.enabled ? '启用' : '停用'
        const effect = !item.enabled
          ? '停用后，地推人员无法再为该行业领取新码。历史数据保留。'
          : boundStaffCount(previous) ? '启用后，地推人员可按当前配置获取推广码。'
            : '启用后，请前往「推广码配置」绑定企微账号并填写推广话术。'
        if (!(await confirm(effect, '确认' + action + '「' + item.name + '」？', '确认' + action))) return
      }
      await request('industries/' + encodeURIComponent(previous.code), { method: 'PATCH', body: { ...item, version: previous.version } })
    } else {
      await request('industries', { method: 'POST', body: { name: item.name, enabled: item.enabled } })
    }
    draft.value = undefined
    ElMessage.success(previous ? '行业已更新' : '已新建行业，请前往「推广码配置」绑定企微账号')
    emit('saved')
  } catch (reason) {
    if (draft.value) error.value = errorMessage(reason)
    else ElMessage.error(errorMessage(reason))
  } finally {
    saving.value = false
  }
}

function toggle(item: Industry) {
  void persist({ ...industryFields(item), enabled: !item.enabled }, item)
}

async function remove(item: Industry) {
  if (inactive.value || item.enabled) return
  saving.value = true
  try {
    if (!(await confirm('删除后将隐藏该行业及其关联配置。历史获客数据保留，行业编码不能再次使用。',
      '确认删除「' + item.name + '」（' + item.code + '）？', '确认删除'))) return
    await request('industries/' + encodeURIComponent(item.code), { method: 'DELETE', body: { version: item.version } })
    draft.value = undefined
    ElMessage.success('行业已删除')
    emit('saved')
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    saving.value = false
  }
}

function save() {
  if (!fields.value || inactive.value || !changed.value) return
  checked.value = true
  if (Object.keys(issues.value).length) {
    void nextTick(() => form.value?.querySelector<HTMLInputElement>('input[aria-invalid="true"]')?.focus())
    return
  }
  void persist(fields.value, original.value)
}
</script>

<template>
  <AccountList :items="items" :search-by="searchBy" placeholder="搜索行业名称或编码">
    <template #tools>
      <el-button id="addIndustry" type="primary" :icon="Plus" :disabled="inactive" @click="edit()">新建行业</el-button>
    </template>
    <template #default="{ rows, filtered, page }">
      <el-table :key="page" height="100%" :scrollbar-tabindex="0" :data="rows" row-key="code" :empty-text="filtered ? '没有符合条件的行业' : '尚未配置行业'" :show-header="!narrow">
        <el-table-column v-if="narrow">
          <template #default="{ row }">
            <div class="record">
              <strong>{{ row.name }} · {{ row.enabled ? '启用中' : '已停用' }}</strong>
              <small class="mono">{{ row.code }}</small>
              <span>已绑企微客服　{{ boundStaffCount(row) }} 个账号</span>
              <div class="row">
                <button class="link edit" :disabled="inactive" :data-code="row.code" @click="edit(row)">编辑</button>
                <button class="link" :class="row.enabled ? 'stop' : 'start'" :disabled="inactive" @click="toggle(row)">
                  {{ row.enabled ? '停用' : '启用' }}
                </button>
              </div>
            </div>
          </template>
        </el-table-column>
        <template v-else>
          <el-table-column label="行业名称" min-width="154">
            <template #default="{ row }">
              <div class="identity">
                <el-icon class="industry-icon" :class="{ off: !row.enabled }" :size="16" aria-hidden="true">
                  <component :is="industryIcon(row.code)" />
                </el-icon>
                <b>{{ row.name }}</b>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="行业编码" min-width="130">
            <template #default="{ row }"><span class="mono">{{ row.code }}</span></template>
          </el-table-column>
          <el-table-column label="已绑企微客服" min-width="115">
            <template #default="{ row }">{{ boundStaffCount(row) }} 个账号</template>
          </el-table-column>
          <el-table-column label="状态" min-width="90">
            <template #default="{ row }">
              <el-tag :type="row.enabled ? 'success' : 'info'" size="small" round>{{ row.enabled ? '启用中' : '已停用' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" align="right" width="105">
            <template #default="{ row }">
              <button class="link edit" :disabled="inactive" :data-code="row.code" @click="edit(row)">编辑</button>
              <button class="link" :class="row.enabled ? 'stop' : 'start'" :disabled="inactive" @click="toggle(row)">
                {{ row.enabled ? '停用' : '启用' }}
              </button>
            </template>
          </el-table-column>
        </template>
      </el-table>
    </template>
  </AccountList>
  <el-dialog v-if="draft" :model-value="true" :title="original ? '编辑行业' : '新建行业'"
             width="min(540px, 95vw)" align-center :before-close="cancel" :show-close="!saving" :close-on-click-modal="false"
             :close-on-press-escape="!saving">
    <form id="industryForm" ref="form" class="form" novalidate @submit.prevent="save">
      <IndustryField v-model="draft.name" label="行业名称" name="name" :maxlength="64" required
                     :disabled="saving" placeholder="请输入行业名称" :error="issues.name" />
      <IndustryField v-if="original" v-model="draft.code" label="行业编码" name="code" :disabled="Boolean(codeLockReason) || saving" :maxlength="32"
                     placeholder="如 IND-FOOD" required :error="issues.code">
        <small v-if="codeLockReason">{{ codeLockReason }}</small>
      </IndustryField>
      <small v-if="!original" class="muted">保存后自动生成行业编码。</small>
      <el-checkbox v-model="draft.enabled" name="enabled" :disabled="saving">启用此行业</el-checkbox>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <div class="row end">
        <button v-if="original && !original.enabled && !draft.enabled" type="button" class="link danger"
                :disabled="inactive" @click="remove(original)">删除行业</button>
        <el-button :disabled="saving" @click="cancel">取消</el-button>
        <el-button type="primary" native-type="submit" :disabled="busy || !changed" :loading="saving">保存</el-button>
      </div>
    </form>
  </el-dialog>
</template>

<style scoped>
.industry-icon { width: 32px; height: 32px; flex: none; border-radius: 8px; color: var(--blue); background: var(--tint) }
.industry-icon.off { color: var(--mute); background: var(--line) }
.edit { margin-right: 12px }
.stop { color: var(--ink) }
.start { color: #07766b }
.danger { margin-right: auto }
</style>
