<script setup lang="ts">
import { computed, ref, shallowRef } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { errorMessage, request, session, welcomeSettings } from '../api'
import WelcomeTemplates from './WelcomeTemplates.vue'
import WelcomeMessages from './WelcomeMessages.vue'
import { validateParts, welcomeCatalog, validateTemplateName } from './welcomeRules'
import type { Industry, StaffOption, WelcomeSettings } from '../models'

const props = defineProps<{
  items: Industry[]; data: WelcomeSettings; staff: StaffOption[]; accounts: string[]; busy: boolean
}>()
const emit = defineEmits<{ close: [reload: boolean] }>()
const templates = shallowRef(props.data.templates)
const managingTemplates = ref(false)
const readOnly = computed(() => !session.value?.csrfToken)
const activeTemplate = ref('')
const templateSaved = ref(false)
const selected = ref([...props.accounts])
const enabled = ref(true)
const parts = ref<string[]>([''])
const initial = ref('')
const saving = ref(false)
const problem = ref('')
const locked = computed(() => saving.value || props.busy)
const normalized = computed(() => parts.value.map(text => text.trim()))
const text = computed(() => normalized.value.join('\n'))
const state = computed(() => JSON.stringify([enabled.value, parts.value]))
const dirty = computed(() => initial.value !== state.value)

// Keep one revision snapshot from when the editor opened, even if the list refreshes.
const { members, resolve, revision } = welcomeCatalog(props.items, props.data)
const available = (code: string) => selected.value.every(id => members.get(code)?.has(id))
const legacy = !props.data.staffDefaults
const code = ref(legacy ? props.items.find(item => available(item.code))?.code ?? '' : '')
const industry = computed(() => props.items.find(item => item.code === code.value))
const recipients = computed(() => code.value ? props.staff.filter(item => members.get(code.value)?.has(item.id)) : props.staff)
const special = computed(() => props.data.overrides.filter(rule => selected.value.includes(rule.staffId)))
const specialNames = computed(() => props.items.filter(item => special.value.some(rule => rule.industryCode === item.code))
  .map(item => item.name).join('、'))
const rules = computed(() => selected.value.map(id => resolve(id, industry.value)))
const mixed = computed(() => rules.value.some(row => row.enabled !== rules.value[0].enabled
  || JSON.stringify(row.parts) !== JSON.stringify(rules.value[0].parts)))
const validScope = computed(() => !!industry.value || !legacy)
const caption = computed(() => industry.value?.name ?? '客服通用')
const canSave = computed(() => !readOnly.value && validScope.value && selected.value.length > 0 && !locked.value)

function loadContent() {
  const first = rules.value[0]
  enabled.value = mixed.value || (first?.enabled ?? true)
  parts.value = mixed.value || !first?.parts.length ? [''] : [...first.parts]
  problem.value = activeTemplate.value = ''
  initial.value = state.value
}
loadContent()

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

async function close() {
  if (saving.value) return
  if (dirty.value && !await confirm('尚未应用的修改将丢失。', '放弃修改？', '放弃修改')) return
  emit('close', templateSaved.value)
}

function changeAccounts(accounts: string[]) {
  selected.value = accounts
  if (!dirty.value) loadContent()
}

async function changeScope(next: string) {
  if (dirty.value && !await confirm('切换生效范围将丢弃未保存的修改。', '切换范围？', '继续切换')) return
  code.value = next
  loadContent()
}

function templatesUpdated(next: WelcomeSettings['templates']) {
  templates.value = next
  templateSaved.value = true
  if (!next.some(row => row.name === activeTemplate.value && JSON.stringify(row.parts) === JSON.stringify(parts.value)))
    activeTemplate.value = ''
}

async function applyTemplate(name: string) {
  const template = templates.value.find(item => item.name === name)
  if (!template || locked.value) return
  if (dirty.value && !await confirm('当前编辑的话术将被模板内容替换。', '使用此模板？', '替换消息')) return
  activeTemplate.value = name
  parts.value = [...template.parts]
  problem.value = ''
}

async function saveTemplate() {
  if (locked.value || readOnly.value) return
  problem.value = validateParts(normalized.value, true)
  if (problem.value) return
  const response = await ElMessageBox.prompt('模板名称', '另存为新模板', {
    confirmButtonText: '保存模板', cancelButtonText: '取消', closeOnClickModal: false,
    inputValidator(value: string) {
      return validateTemplateName(value ?? '', templates.value) || true
    },
  }).catch(() => null)
  if (!response) return
  const name = response.value.trim()
  saving.value = true
  try {
    const data = await welcomeSettings({ method: 'POST', body: { name, parts: normalized.value } }, '/templates')
    templatesUpdated(data.templates)
    activeTemplate.value = name
    ElMessage.success('已保存模板，客服设置保持不变')
  } catch (error) {
    problem.value = errorMessage(error)
  } finally {
    saving.value = false
  }
}

async function save(reset = false) {
  if (!canSave.value) return
  problem.value = reset ? '' : validateParts(normalized.value, enabled.value)
  if (problem.value) return
  const action = reset ? '删除当前范围的自定义话术，恢复默认发送规则' : enabled.value
    ? '覆盖所选账号的话术并开启自动发送' : '关闭自动发送，欢迎语和群码都将停止发送'
  const item = industry.value
  const body = { enabled: enabled.value, parts: reset || !text.value.trim() ? [] : normalized.value, reset }
  const ids = [...selected.value]
  const exceptions = !item && specialNames.value ? ' ' + specialNames.value + '的专属话术仍然优先。' : ''
  saving.value = true
  try {
    if (!await confirm(action + '。仅影响新签发的推广码。' + exceptions, caption.value + ' · ' + ids.length + ' 个账号',
      reset ? '确认恢复' : '确认应用')) return
    if (item) {
      await welcomeSettings({ method: 'POST', body: { ...body, industryCode: item.code, version: item.version, staffIds: ids } }, '/batch')
    } else {
      const accounts = ids.map(revision)
      await request<WelcomeSettings>('welcome/staff', { method: 'POST', body: { ...body, accounts } })
    }
    ElMessage.success(reset ? '已恢复默认发送规则' : '已保存客服话术')
    emit('close', true)
  } catch (error) {
    problem.value = errorMessage(error)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="editor">
    <div class="row actions">
      <el-button :disabled="saving" @click="close">← 返回</el-button>
      <el-checkbox v-model="enabled" class="tools-end" :disabled="locked">添加后自动发送</el-checkbox>
      <el-button type="primary" :disabled="!canSave" :loading="saving" @click="save()">保存并应用话术</el-button>
    </div>
    <WelcomeTemplates v-if="managingTemplates" :templates="templates"
                      @updated="templatesUpdated" @close="managingTemplates = false" />
    <p v-if="problem" class="error" role="alert">{{ problem }}</p>
    <section class="panel">
      <div class="pickers">
        <div>
          <div class="panelhead">
            <b>应用到企微客服账号（可多选）</b>
            <small>已选 {{ selected.length }} 个账号</small>
          </div>
          <el-select :model-value="selected" multiple filterable collapse-tags collapse-tags-tooltip
                     :max-collapse-tags="2" :multiple-limit="100" :disabled="locked"
                     aria-label="应用到企微客服账号" placeholder="选择客服，最多 100 个账号" @change="changeAccounts">
            <el-option v-for="item in recipients" :key="item.id" :value="item.id"
                       :label="item.name === item.id ? item.id : item.name + ' · ' + item.id" />
          </el-select>
        </div>
        <div>
          <div class="panelhead">
            <b>话术模板</b>
            <div class="row">
              <button class="link" :disabled="locked" @click="managingTemplates = true">管理模板</button>
              <button v-if="!readOnly" class="link" :disabled="locked" @click="saveTemplate">另存为新模板</button>
            </div>
          </div>
          <el-select :model-value="activeTemplate" :placeholder="templates.length ? '选择并套用模板' : '暂无模板'"
                     aria-label="话术模板" filterable :disabled="locked || !templates.length" @change="applyTemplate">
            <el-option v-for="item in templates" :key="item.name" :value="item.name"
                       :label="item.name + '（' + item.parts.length + ' 段）'" />
          </el-select>
        </div>
      </div>
      <div class="row scope">
        <b>适用场景</b>
        <el-select :model-value="code" aria-label="适用场景" :empty-values="[null, undefined]" :disabled="locked" placeholder="选择行业" @change="changeScope">
          <el-option v-if="!legacy" value="" label="客服通用" />
          <el-option v-for="item in items" :key="item.code" :value="item.code" :disabled="!available(item.code)"
                     :label="item.name + ' · 行业专属'" />
        </el-select>
        <small>按实际接待客服匹配，优先使用行业专属话术，其次是客服通用、行业默认。</small>
        <button v-if="rules.some(row => row.custom)" class="link tools-end" :disabled="!canSave" @click="save(true)">
          {{ industry ? '撤销行业专属话术' : '恢复行业默认' }}
        </button>
      </div>
      <p v-if="legacy" class="muted">尚未执行 011-staff-settings.sql，仅可配置已分配到同一行业的账号。</p>
      <p v-if="!industry && specialNames" class="muted">{{ specialNames }}中已配置的行业专属话术将继续生效。</p>
      <p v-if="mixed" class="overwrite-notice">所选账号的原话术不同。保存后将统一覆盖当前范围的设置。</p>
    </section>
    <section class="panel">
      <WelcomeMessages v-model="parts" :title="caption + ' · 加好友欢迎语'"
                       :locked="locked" @update:model-value="activeTemplate = ''" />
      <p v-if="enabled" class="muted">每次添加只发送一套话术。各段依次换行，合为一条文字。切换上方场景可分别配置其他行业。</p>
      <p v-if="!enabled" class="muted">自动发送已关闭，欢迎语和群码均不发送。</p>
      <p v-else-if="industry?.groupDismissed" class="error">目标群已解散。请更换或清空行业默认客户群，再重新领码。</p>
      <p v-else-if="industry?.groupId" class="muted">附带群码图片 · {{ industry.groupId }}。缺少可用素材时，整条欢迎消息将跳过发送。</p>
      <p v-else-if="!industry" class="muted">已配置客户群的行业沿用各自的群码设置。</p>
    </section>
  </div>
</template>

<style scoped>
.editor { overflow-wrap: anywhere }
.actions, .panelhead, .scope { flex-wrap: wrap; gap: 8px }
.actions .el-checkbox { margin-right: 6px }
.pickers { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 18px }
.pickers .panelhead { min-height: 28px; margin-bottom: 6px; gap: 4px }
.pickers small { color: var(--blue) }
.scope { margin-top: 14px }
.scope .el-select { width: 190px }
.editor b { font-size: 13px; font-weight: 550 }
.muted, .overwrite-notice { margin-top: 10px }
@media (max-width: 760px) {
  .pickers { grid-template-columns: minmax(0, 1fr) }
  .actions .el-checkbox { margin-right: 0 }
}
</style>
