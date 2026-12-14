<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { errorMessage, request, session } from '../api'
import AdministratorPasswordFields from './AdministratorPasswordFields.vue'
import { hasMenu, menuNames } from '../adminMenus'
import type { Administrator, AdminRole } from '../models'
import { accountFields, accountIssues, canChangeAccess } from '../administrators'

const props = defineProps<{ person?: Administrator; busy: boolean; roles: AdminRole[] }>()
const emit = defineEmits<{ saved: [item: Administrator]; close: [] }>()
const initial = props.person
const username = ref(initial?.username ?? '')
const name = ref(initial?.name ?? '')
const phone = ref(initial?.phone ?? '')
const initialRole = initial?.role ?? props.roles.find(item => item.code === 'OPERATOR')?.code ?? ''
const role = ref(initialRole)
const selectedRole = computed(() => props.roles.find(item => item.code === role.value))
const scope = computed(() => menuNames(selectedRole.value?.menus ?? []))
const password = ref('')
const confirmation = ref('')
const saving = ref(false)
const problem = ref('')
const check = ref(false)
const immutable = !canChangeAccess(initial)
const fields = computed(() => accountFields({
  name: name.value, username: username.value, phone: phone.value, role: role.value,
  password: password.value,
}, initial))
function clearPassword() {
  password.value = confirmation.value = ''
}
const changed = computed(() => !initial || initial.name !== fields.value.name || initial.phone !== fields.value.phone
  || initial.role !== fields.value.role)
const issues = computed<ReturnType<typeof accountIssues>>(() => check.value
  ? accountIssues(fields.value, initial, confirmation.value) : {})

async function close() {
  if (saving.value) return
  const dirty = initial ? changed.value : username.value || name.value || phone.value || password.value || confirmation.value || role.value !== initialRole
  if (dirty) {
    try {
      await ElMessageBox.confirm('未保存的内容将丢失。', '放弃修改？', { cancelButtonText: '继续编辑', confirmButtonText: '放弃修改' })
    } catch { return }
  }
  clearPassword()
  emit('close')
}

async function save() {
  if (props.busy || saving.value || !changed.value || !hasMenu(session.value, 'accounts')) return
  check.value = true
  problem.value = ''
  if (Object.keys(issues.value).length) return
  saving.value = true
  try {
    if (selectedRole.value?.menus.includes('accounts') && initial?.role !== role.value) {
      try {
        await ElMessageBox.confirm('该账号将获得管理其他管理员的权限。', '确认保存「' + name.value.trim() + '」？', {
          type: 'warning', cancelButtonText: '取消', confirmButtonText: '确认保存',
        })
      } catch { return }
    }
    const updated = await request<Administrator>(initial ? 'accounts/' + encodeURIComponent(initial.id) : 'accounts', {
      method: initial ? 'PATCH' : 'POST',
      body: fields.value,
    })
    clearPassword()
    ElMessage.success(initial ? '管理员账号已更新' : '管理员账号已新增')
    emit('saved', updated)
  } catch (reason) {
    problem.value = errorMessage(reason)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-dialog :model-value="true" :title="initial ? '编辑管理员' : '新增管理员'" width="min(540px, 96vw)" append-to-body
             :before-close="close" :close-on-click-modal="false" :show-close="!saving" :close-on-press-escape="!saving">
    <form class="form" novalidate @submit.prevent="save">
      <div class="form-pair">
        <label for="account-name">
          <span>管理员姓名 <b aria-hidden="true">*</b></span>
          <el-input id="account-name" v-model="name" maxlength="64" placeholder="请输入姓名" :disabled="saving" required
                    :aria-invalid="Boolean(issues.name)" />
          <small v-if="issues.name" class="danger" role="alert">{{ issues.name }}</small>
        </label>
        <label for="account-username">
          <span>登录账号 <b aria-hidden="true">*</b></span>
          <el-input id="account-username" v-model="username" maxlength="64" placeholder="2 至 64 位登录账号"
                    :disabled="saving || Boolean(initial)" autocomplete="off" required :aria-invalid="Boolean(issues.username)" />
          <small v-if="issues.username" class="danger" role="alert">{{ issues.username }}</small>
        </label>
      </div>
      <AdministratorPasswordFields v-if="!initial" v-model:password="password" v-model:confirmation="confirmation" pair
                                   title="登录密码" :issues="issues" :busy="saving" />
      <div class="form-pair">
        <label for="account-phone">
          <span>手机号</span>
          <el-input id="account-phone" v-model="phone" :disabled="saving" type="tel" maxlength="20" placeholder="选填"
                    autocomplete="off" :aria-invalid="Boolean(issues.phone)" />
          <small v-if="issues.phone" class="danger" role="alert">{{ issues.phone }}</small>
        </label>
        <label for="account-role">
          <span>角色权限 <b aria-hidden="true">*</b></span>
          <el-select id="account-role" v-model="role" :disabled="saving || immutable" aria-label="管理员角色" aria-required="true">
            <el-option v-for="item in roles" :key="item.code" :value="item.code" :label="item.name" />
          </el-select>
          <small v-if="issues.role" class="danger" role="alert">{{ issues.role }}</small>
        </label>
      </div>
      <div v-if="selectedRole" class="role-scope">
        <b>可访问菜单</b>
        <span v-for="label in scope" :key="label">{{ label }}</span>
        <small v-if="!scope.length">暂无可用菜单</small>
      </div>
      <p v-if="problem" class="error" role="alert">{{ problem }}</p>
      <div class="row end">
        <el-button :disabled="saving" @click="close">取消</el-button>
        <el-button native-type="submit" type="primary" :loading="saving" :disabled="busy || !changed">保存</el-button>
      </div>
    </form>
  </el-dialog>
</template>

<style scoped>
.form label b { color: #bc2626 }
.role-scope { display: flex; align-items: center; flex-wrap: wrap; gap: 6px; font-size: 12px }
.role-scope b { width: 100%; color: var(--mute); margin-bottom: 2px }
.role-scope span { background: var(--tint); border-radius: 4px; padding: 3px 7px; color: var(--blue) }
.form small.danger { color: #ab2323 }
</style>
