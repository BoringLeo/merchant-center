<script setup lang="ts">
import { computed, ref, shallowRef } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { errorMessage, session, welcomeSettings } from '../api'
import type { WelcomeSettings } from '../models'
import WelcomeMessages from './WelcomeMessages.vue'
import { filterTemplates, validateParts, validateTemplateName } from './welcomeRules'

type Template = WelcomeSettings['templates'][number]
const props = defineProps<{ templates: Template[] }>()
const emit = defineEmits<{ updated: [templates: Template[]]; close: [] }>()
const open = ref(true)
const readOnly = computed(() => !session.value?.csrfToken)
const busy = ref(false)
const query = ref('')
const problem = ref('')
const visible = computed(() => filterTemplates(props.templates, query.value))
const original = shallowRef<Template>()
const draft = ref<Template>()
const title = computed(() => draft.value ? (original.value ? '编辑话术模板' : '新建话术模板') : '话术模板')

function edit(entry?: Template) {
  if (busy.value || readOnly.value) return
  original.value = entry
  draft.value = { name: entry?.name ?? '', parts: [...(entry?.parts ?? [''])] }
  problem.value = ''
}

function showList() {
  draft.value = original.value = undefined
  problem.value = ''
}

async function dismiss(done?: () => void) {
  if (busy.value) return
  const current = draft.value
  if (current && (current.name !== (original.value?.name ?? '')
    || JSON.stringify(current.parts) !== JSON.stringify(original.value?.parts ?? ['']))) {
    try {
      await ElMessageBox.confirm('未保存的模板内容将丢失。', '放弃修改？', {
        type: 'warning', confirmButtonText: '放弃修改', cancelButtonText: '继续编辑', closeOnClickModal: false,
      })
    } catch { return }
  }
  if (done) done()
  else showList()
}

async function update(action: () => Promise<WelcomeSettings>, success?: string) {
  if (busy.value) return
  busy.value = true
  problem.value = ''
  try {
    const data = await action()
    emit('updated', data.templates)
    if (success) {
      ElMessage.success(success)
      query.value = ''
      showList()
    }
  } catch (error) {
    problem.value = errorMessage(error)
  } finally {
    busy.value = false
  }
}

function save() {
  if (!draft.value || busy.value || readOnly.value) return
  const updated = { name: draft.value.name.trim(), parts: draft.value.parts.map(part => part.trim()) }
  const previous = original.value
  problem.value = validateTemplateName(updated.name, props.templates, previous?.name) || validateParts(updated.parts, true)
  if (problem.value) return
  void update(() => welcomeSettings(previous
    ? { method: 'PATCH', body: { previous, updated } }
    : { method: 'POST', body: updated }, '/templates'), '话术模板已保存')
}

async function remove(entry: Template) {
  if (busy.value || readOnly.value) return
  try {
    await ElMessageBox.confirm('删除「' + entry.name + '」后无法恢复。已应用的客服话术保持不变。', '删除话术模板？', {
      type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消', closeOnClickModal: false,
    })
  } catch { return }
  await update(() => welcomeSettings({ method: 'DELETE', body: entry }, '/templates'), '话术模板已删除')
}
</script>

<template>
  <el-dialog v-model="open" :title="title" width="min(680px, 94vw)" append-to-body
             :before-close="dismiss" :close-on-click-modal="false" @closed="emit('close')">
    <template v-if="draft">
      <div class="scroll-area">
        <label class="name-label"><span>模板名称</span>
          <el-input v-model="draft.name" :maxlength="64" show-word-limit aria-label="模板名称" required
                    placeholder="填写模板名称" :disabled="busy" />
        </label>
        <WelcomeMessages v-model="draft.parts" title="欢迎语段落" :locked="busy" />
      </div>
    </template>
    <template v-else>
      <div class="row controls">
        <el-input v-model="query" clearable type="search" placeholder="搜索模板名称或内容" aria-label="搜索模板名称或内容" />
        <el-button :disabled="busy" @click="update(() => welcomeSettings({}))">刷新</el-button>
        <el-button v-if="!readOnly" type="primary" :disabled="busy" @click="edit()">新建模板</el-button>
      </div>
      <div class="scroll-area" v-loading="busy">
        <article v-for="entry in visible" :key="entry.name">
          <div class="row">
            <b>{{ entry.name }}</b>
            <button v-if="!readOnly" class="link tools-end" :disabled="busy" @click="edit(entry)">编辑</button>
            <button v-if="!readOnly" class="link danger" :disabled="busy" @click="remove(entry)">删除</button>
          </div>
          <ol><li v-for="(part, index) in entry.parts" :key="index">{{ part }}</li></ol>
        </article>
        <div v-if="!visible.length" class="empty">{{ query.trim() ? '没有符合条件的模板' : '暂无话术模板' }}</div>
      </div>
    </template>
    <div v-if="problem" class="error" role="alert">{{ problem }}</div>
    <template #footer>
      <div class="row foot">
        <small>修改或删除模板不影响已应用的客服话术。</small>
        <div v-if="draft" class="row">
          <el-button :disabled="busy" @click="dismiss()">取消</el-button>
          <el-button type="primary" :loading="busy" :disabled="readOnly" @click="save">保存模板</el-button>
        </div>
        <el-button v-else :disabled="busy" @click="open = false">关闭</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.controls { margin-bottom: 14px }
.controls .el-input { flex: 1; min-width: 0 }
.scroll-area { max-height: min(54vh, 510px); overflow: auto; overscroll-behavior: contain; padding: 1px 5px 2px 1px }
article { border: 1px solid var(--line); border-radius: 9px; padding: 12px 16px; overflow-wrap: anywhere }
article + article { margin-top: 12px }
article .link { flex-shrink: 0 }
article b { color: var(--ink) }
article ol { margin: 8px 0 0; padding: 0 0 0 1.5em; line-height: 1.65; white-space: pre-wrap }
.name-label { display: grid; gap: 7px; margin-bottom: 16px; font-weight: 550 }
.name-label span::before { content: '* '; color: var(--el-color-danger) }
.foot { flex-wrap: wrap; text-align: left }
.foot .row { margin-left: auto }
.error { margin-top: 10px }
</style>
