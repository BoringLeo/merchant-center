<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { errorMessage, request } from '../api'
import type { Industry } from '../models'
import IndustryField from './IndustryField.vue'

const props = defineProps<{ item: Industry; busy: boolean }>()
const emit = defineEmits<{ saved: [] }>()
const saving = ref(false)
const problem = ref('')
type Defaults = Pick<Industry,'code' | 'name' | 'version' | 'welcomeText' | 'groupId'> & { welcomeImage: string }
const source = ref<Defaults>()
const draft = ref<Defaults>()
const changed = computed(() => JSON.stringify(draft.value) !== JSON.stringify(source.value))

function edit() {
  const { code, name, version, welcomeText, groupId, welcomeImage } = props.item
  source.value = { code, name, version, welcomeText, groupId, welcomeImage: welcomeImage || '' }
  draft.value = { ...source.value }
  problem.value = ''
}

async function close() {
  if (saving.value) return
  if (changed.value) {
    try {
      await ElMessageBox.confirm('未保存的欢迎设置将丢失。', '放弃修改？',
        { confirmButtonText: '放弃修改', cancelButtonText: '继续编辑' })
    } catch { return }
  }
  draft.value = undefined
}

async function save() {
  const row = draft.value
  if (!row || !changed.value || saving.value || props.busy) return
  const groupId = row.groupId.trim()
  const welcomeImage = row.welcomeImage.trim()
  if (/\s|[,，]/u.test(groupId)) {
    problem.value = '请填写单个客户群 ID。'
    return
  }
  if (!groupId && welcomeImage) {
    problem.value = '请先填写客户群 ID，或清空群码素材。'
    return
  }
  problem.value = ''
  saving.value = true
  try {
    await request('welcome/defaults/' + encodeURIComponent(row.code), {
      method: 'PATCH', body: { version: row.version, welcomeText: row.welcomeText.trim(), groupId, welcomeImage },
    })
    draft.value = undefined
    ElMessage.success('欢迎设置已保存，对新签发的客服码生效')
    emit('saved')
  } catch (error) {
    problem.value = errorMessage(error)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <button class="link" :disabled="busy" @click="edit">编辑默认设置</button>
  <el-dialog v-if="draft" :model-value="true" :title="'加友后欢迎设置 · ' + draft.name" width="min(590px, 96vw)"
             :before-close="close" :close-on-click-modal="false" :show-close="!saving" append-to-body>
    <form class="form" @submit.prevent="save">
      <IndustryField v-model="draft.welcomeText" label="默认欢迎语" name="welcomeText" type="textarea" :rows="4"
                     :disabled="saving" :maxlength="1000" placeholder="留空时，仅发送已单独配置的客服话术" show-word-limit />
      <IndustryField v-model="draft.groupId" label="客户群 ID（选填）" name="groupId" :disabled="saving"
                     :maxlength="128" placeholder="留空时只发文字，不统计入群" />
      <IndustryField v-if="draft.groupId.trim() || draft.welcomeImage" v-model="draft.welcomeImage"
                     label="群码素材（选填）" name="welcomeImage" :maxlength="1600" :disabled="saving"
                     placeholder="企微图片地址或 media:素材ID，留空沿用群映射" />
      <p class="hint">仅影响新签发的客服码。自定义话术优先于默认欢迎语。</p>
      <p v-if="problem" class="error" role="alert">{{ problem }}</p>
      <div class="row end">
        <el-button :disabled="saving" @click="close">取消</el-button>
        <el-button type="primary" native-type="submit" :loading="saving" :disabled="!changed || busy">保存设置</el-button>
      </div>
    </form>
  </el-dialog>
</template>

<style scoped>
.hint { color: var(--mute); font-size: 13px; margin: 8px 0 16px }
</style>
