<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { hasMenu } from '../adminMenus'
import type { Administrator } from '../models'
import { canChangeAccess, canChangeOwnPassword, passwordAction, passwordIssues } from '../administrators'
import { endSession, errorMessage, session, updatePassword } from '../api'
import AdministratorPasswordFields from './AdministratorPasswordFields.vue'

const props = defineProps<{ target?: Administrator }>()
const emit = defineEmits<{ close: []; saved: [] }>()
const target = props.target
const title = target ? passwordAction(target) : '修改密码'
const allowed = computed(() => target
  ? canChangeAccess(target) && hasMenu(session.value, 'accounts') && !!session.value?.csrfToken
  : canChangeOwnPassword(session.value))
const currentPassword = ref('')
const password = ref('')
const confirmation = ref('')
const saving = ref(false)
const problem = ref('')
const check = ref(false)
const issues = computed(() => check.value
  ? passwordIssues(password.value, confirmation.value, target ? undefined : currentPassword.value)
  : {})

function clear() {
  currentPassword.value = password.value = confirmation.value = ''
}

function close() {
  if (saving.value) return
  clear()
  emit('close')
}

async function save() {
  if (saving.value || !allowed.value) return
  check.value = true
  problem.value = ''
  if (Object.keys(issues.value).length) return
  saving.value = true
  try {
    if (target?.hasPassword) {
      try {
        await ElMessageBox.confirm('重置后，账号「' + target.username + '」需要重新登录。', '确认重置密码？', {
          type: 'warning', confirmButtonText: '确认重置', cancelButtonText: '取消', closeOnClickModal: false,
        })
      } catch { return }
    }
    await updatePassword(password.value, target ? { target } : { currentPassword: currentPassword.value })
    clear()
    if (target) {
      ElMessage.success(target.hasPassword ? '密码已重置' : '密码已设置')
      emit('saved')
    } else {
      endSession()
      ElMessage.success('密码已修改，请重新登录')
    }
  } catch (reason) {
    problem.value = errorMessage(reason)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-dialog :model-value="true" :title="title" width="min(430px, 94vw)" append-to-body
             :before-close="close" :close-on-click-modal="false" :show-close="!saving" :close-on-press-escape="!saving">
    <form class="form" novalidate @submit.prevent="save">
      <div class="owner">登录账号 <b>{{ target?.username ?? session?.username }}</b></div>
      <label v-if="!target" for="account-current-password">
        <span>当前密码 <b aria-hidden="true">*</b></span>
        <el-input id="account-current-password" v-model="currentPassword" type="password" autocomplete="current-password"
                  :maxlength="128" required placeholder="请输入当前密码" :disabled="saving"
                  :aria-invalid="Boolean(issues.currentPassword)" />
        <small v-if="issues.currentPassword" class="danger" role="alert">{{ issues.currentPassword }}</small>
      </label>
      <AdministratorPasswordFields v-model:password="password" v-model:confirmation="confirmation"
                                   :title="target && !target.hasPassword ? '登录密码' : '新密码'" :issues="issues" :busy="saving" />
      <small v-if="!target">修改后需要重新登录。</small>
      <p v-if="problem" class="error" role="alert">{{ problem }}</p>
      <div class="row end">
        <el-button :disabled="saving" @click="close">取消</el-button>
        <el-button native-type="submit" type="primary" :disabled="!allowed" :loading="saving">{{ title }}</el-button>
      </div>
    </form>
  </el-dialog>
</template>

<style scoped>
.owner { margin-bottom: 14px; line-height: 1.6; overflow-wrap: anywhere; color: var(--mute) }
.owner b { margin-left: 8px; color: var(--ink) }
label b, .danger { color: #ab2323 }
</style>
