<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { request, errorMessage } from '../api'
import type { Industry, StaffOption } from '../models'
import { promotionFields, promotionIssues, type Promotion, type PromotionDraft } from '../promotions'

const props = defineProps<{
  item?: Promotion
  industry: string
  byCode: Map<string, Industry>
  busy: boolean
}>()
const emit = defineEmits<{ cancel: []; saved: [code: string] }>()
const draft = ref<PromotionDraft>(props.item ? promotionFields(props.item) : {
  industryCode: props.industry, staffIds: [], pitch: '',
})
const initial = JSON.stringify(draft.value)
const fields = computed(() => promotionFields(draft.value))
const changed = computed(() => JSON.stringify(fields.value) !== initial)
const checked = ref(false)
const saving = ref(false)
const error = ref('')
const form = ref<HTMLFormElement>()
// Existing labels travel with the promotion. Fetch the full local directory on first open only.
const directory = shallowRef<StaffOption[]>()
const staff = computed(() => directory.value ?? Object.entries(props.item?.staffNames ?? {}).map(([id, name]) => ({ id, name })))
const staffNames = computed(() => new Map(staff.value.map(person => [person.id, person.name])))
const loadingStaff = ref(false)
const staffError = ref('')
const controller = new AbortController()
onBeforeUnmount(() => controller.abort())

async function loadStaff() {
  if (loadingStaff.value) return
  loadingStaff.value = true
  staffError.value = ''
  try {
    const options = await request<StaffOption[]>('staff-options', { signal: controller.signal })
    if (!Array.isArray(options) || options.some(person => !person?.id || !person.name))
      throw new Error('客服名单格式异常')
    directory.value = options
  } catch (reason) {
    if (!controller.signal.aborted) staffError.value = '客服名单加载失败。' + errorMessage(reason)
  } finally {
    loadingStaff.value = false
  }
}
function openStaff(open: boolean) {
  if (open && !directory.value) void loadStaff()
}

const issues = computed(() => checked.value ? promotionIssues(fields.value, props.byCode, staffNames.value) : {})
const unavailable = computed(() => draft.value.staffIds.filter(id => !staffNames.value.has(id)))
const blocked = computed(() => props.busy || loadingStaff.value || Boolean(staffError.value) || directory.value?.length === 0)
watch(draft, () => { error.value = '' }, { deep: true })

function staffLabel(person: StaffOption) {
  return person.name === person.id ? person.name : person.name + '（' + person.id + '）'
}

async function cancel() {
  if (saving.value) return
  if (changed.value) {
    try {
      await ElMessageBox.confirm('当前修改尚未保存。', '放弃修改？', {
        type: 'warning', confirmButtonText: '放弃修改', cancelButtonText: '取消', closeOnClickModal: false,
      })
    } catch {
      return
    }
  }
  emit('cancel')
}

async function save() {
  if (saving.value || blocked.value || (props.item && !changed.value)) return
  checked.value = true
  if (Object.keys(issues.value).length) {
    await nextTick()
    form.value?.querySelector<HTMLElement>('[aria-invalid="true"] input, input[aria-invalid="true"], textarea[aria-invalid="true"]')?.focus()
    return
  }
  const row = props.item
  const body = fields.value
  saving.value = true
  error.value = ''
  try {
    if (row) {
      await request('promotions/' + encodeURIComponent(row.id), { method: 'PATCH', body: { ...body, version: row.version } })
    } else {
      await request('promotions', { method: 'POST', body })
    }
    ElMessage.success('推广码配置已保存')
    emit('saved', body.industryCode)
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-dialog :model-value="true" class="promotion-dialog" align-center width="min(610px, 95vw)"
             :title="item ? '编辑推广码配置' : '新建推广码配置'" :before-close="cancel" :show-close="!saving"
             :close-on-click-modal="false" :close-on-press-escape="!saving">
    <template #header="{ titleId, titleClass }">
      <h2 :id="titleId" :class="titleClass">{{ item ? '编辑推广码配置' : '新建推广码配置' }}</h2>
      <small>选择行业、绑定企微账号并配置推广话术</small>
    </template>
    <form id="promotionForm" ref="form" class="form" novalidate @submit.prevent="save">
      <div class="field">
        <div class="field-label">
          <label for="promotion-industry">行业<span aria-hidden="true"> *</span></label>
        </div>
        <el-select id="promotion-industry" v-model="draft.industryCode" name="industryCode" filterable
                   placeholder="请选择行业" :disabled="Boolean(item) || saving" aria-label="行业"
                   :aria-invalid="Boolean(issues.industryCode)" aria-required="true">
          <el-option v-for="row in byCode.values()" :key="row.code" :value="row.code"
                     :label="row.name + (row.enabled ? '' : '（已停用）')" />
        </el-select>
        <small v-if="issues.industryCode" class="field-error" role="alert">{{ issues.industryCode }}</small>
      </div>
      <div class="field">
        <div class="field-label">
          <label for="promotion-staff">绑定企微账号（多选）<span aria-hidden="true"> *</span></label>
          <button v-if="directory || staffError || loadingStaff" class="link" type="button" :disabled="saving || loadingStaff" @click="loadStaff">
            {{ loadingStaff ? '加载中…' : staffError ? '重试' : '刷新名单' }}
          </button>
        </div>
        <el-select id="promotion-staff" v-model="draft.staffIds" name="staffIds" aria-label="绑定企微账号"
                   placeholder="按姓名或账号搜索，最多 100 人" multiple :multiple-limit="100" filterable clearable :reserve-keyword="false"
                   collapse-tags collapse-tags-tooltip :max-collapse-tags="2" :loading="loadingStaff"
                   @visible-change="openStaff" :disabled="saving" :aria-invalid="Boolean(issues.staffIds)"
                   aria-required="true" no-match-text="没有匹配的客服" no-data-text="暂无可用客服">
          <el-option v-for="person in staff" :key="person.id" :value="person.id" :label="staffLabel(person)" />
        </el-select>
        <small v-if="staffError" role="alert" class="field-error">{{ staffError }}</small>
        <small v-else-if="!loadingStaff && directory?.length === 0">暂无可用客服，请核对企微配置及最近一次同步结果。</small>
        <small v-else-if="!loadingStaff && unavailable.length" class="field-error">
          以下账号已不可用，请移除后再保存。{{ unavailable.join('、') }}
        </small>
        <small v-else-if="issues.staffIds" class="field-error" role="alert">{{ issues.staffIds }}</small>
        <small v-else>多名可用客服共用一个二维码，商家添加后由企微确认接待人。</small>
      </div>
      <div class="field">
        <div class="field-label">
          <label for="promotion-pitch">推广话术<span aria-hidden="true"> *</span></label>
          <small>地推人员 H5 端展示</small>
        </div>
        <el-input id="promotion-pitch" v-model="draft.pitch" name="pitch" type="textarea" :rows="5" :maxlength="1000"
                  :disabled="saving" placeholder="请输入推广话术" required :aria-invalid="Boolean(issues.pitch)" show-word-limit />
        <small v-if="issues.pitch" class="field-error" role="alert">{{ issues.pitch }}</small>
      </div>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
    </form>
    <template #footer>
      <el-button :disabled="saving" @click="cancel">取消</el-button>
      <el-button type="primary" native-type="submit" form="promotionForm" :disabled="blocked || (Boolean(item) && !changed)"
                 :loading="saving">保存推广配置</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.field { display: grid; gap: 6px; grid-template-columns: minmax(0, 1fr) }
.field + .field { margin-top: 17px }
.field-label { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 4px }
.form .field-label label:not(.el-checkbox) { display: inline; margin: 0; font-weight: 500 }
.field-label button { padding: 0; font-size: 12px }
.field-label label span, .field-error { color: #bf3030; overflow-wrap: anywhere }
:global(.promotion-dialog.el-dialog) { overflow: hidden; padding-bottom: 0 }
:global(.promotion-dialog .el-dialog__header) { border-bottom: 1px solid var(--line); margin-bottom: 18px; padding-bottom: 14px }
:global(.promotion-dialog .el-dialog__footer) {
  background: #f5f8fc;
  margin: 20px calc(-1 * var(--el-dialog-padding-primary)) 0;
  padding: 14px var(--el-dialog-padding-primary);
  border-top: 1px solid var(--line);
}
</style>
