<script setup lang="ts">
import { computed, ref, shallowRef, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { errorMessage, request, session } from '../api'
import { hasMenu, menuNames } from '../adminMenus'
import type { Administrator, AdminRole } from '../models'
import { canChangeAccess, canChangeOwnPassword, filterAdministrators, isManaged, passwordAction } from '../administrators'
import { useNarrowScreen } from '../useNarrowScreen'
import AdministratorEditor from '../components/AdministratorEditor.vue'

const props = defineProps<{ items: Administrator[]; roles: AdminRole[]; busy: boolean }>()
const emit = defineEmits<{ saved: []; password: [person: Administrator] }>()
const narrow = useNarrowScreen()
const keyword = ref('')
const role = ref<Administrator['role'] | ''>('')
const status = ref('')
const page = ref(1)
const pageSize = 15
const editing = shallowRef<Administrator>()
const dialog = ref(false)
const updating = ref(false)
const locked = computed(() => props.busy || updating.value || dialog.value || !session.value?.csrfToken)
const roleMap = computed(() => new Map(props.roles.map(role => [role.code, role])))
function roleScope(code: string) {
  return menuNames(roleMap.value.get(code)?.menus ?? []).join('、') || '暂无可用菜单'
}

function passwordButton(row: Administrator) {
  if (row.current ? !canChangeOwnPassword(session.value) : !hasMenu(session.value, 'accounts')) return ''
  return passwordAction(row)
}
const filtered = computed(() => filterAdministrators(props.items, keyword.value, role.value, status.value))
const offset = computed(() => (page.value - 1) * pageSize)
const rows = computed(() => filtered.value.slice(offset.value, offset.value + pageSize))

watch([keyword, role, status], () => { page.value = 1 })
watch(filtered, items => { page.value = Math.max(1, Math.min(page.value, Math.ceil(items.length / pageSize))) })

const time = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
})
function lastLogin(stamp?: string | null) {
  return stamp && Number.isFinite(Date.parse(stamp)) ? time.format(new Date(stamp)).replaceAll('/', '-') : '—'
}
function phone(value?: string | null) {
  return value ? value.replace(/^(\d{3})(\d{4})(\d{4})$/, '$1 $2 $3') : '—'
}

function edit(person?: Administrator) {
  if (locked.value) return
  editing.value = person
  dialog.value = true
}
function saved(item: Administrator) {
  dialog.value = false
  if (editing.value?.current && session.value) session.value = { ...session.value, name: item.name }
  if (!editing.value) {
    keyword.value = ''
    role.value = ''
    status.value = ''
    page.value = 1
  }
  emit('saved')
}
async function toggle(person: Administrator) {
  if (!canChangeAccess(person) || locked.value) return
  updating.value = true
  const action = person.enabled ? '停用' : '启用'
  try {
    const effect = person.enabled ? '停用后，已有登录会话也将失效。' : '启用后可按原角色权限登录。'
    await ElMessageBox.confirm('确认' + action + '「' + person.name + '」的管理员账号？' + effect, action + '管理员', {
      type: 'warning', cancelButtonText: '取消', confirmButtonText: '确认' + action,
    })
  } catch {
    updating.value = false
    return
  }
  try {
    const { username, name, phone, role, enabled, version } = person
    await request('accounts/' + encodeURIComponent(person.id), {
      method: 'PATCH', body: { username, name, phone, role, enabled: !enabled, version },
    })
    ElMessage.success('已' + action + '管理员账号')
    emit('saved')
  } catch (error) {
    ElMessage.error(errorMessage(error))
  } finally {
    updating.value = false
  }
}
</script>

<template>
  <section class="panel accounts" aria-label="平台管理员账号">
    <div class="list-tools">
      <el-input v-model="keyword" type="search" placeholder="搜索管理员姓名、账号或手机号" aria-label="搜索管理员姓名、账号或手机号" clearable>
        <template #prefix>
          <svg width="15" height="15" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
            <circle cx="10" cy="10" r="6.5" /><path d="m15 15 5.5 5.5" />
          </svg>
        </template>
      </el-input>
      <el-select v-model="role" aria-label="角色权限" placeholder="全部角色">
        <el-option value="" label="全部角色" />
        <el-option v-for="item in roles" :key="item.code" :label="item.name" :value="item.code" />
      </el-select>
      <el-select v-model="status" aria-label="启停状态" placeholder="全部状态">
        <el-option value="" label="全部状态" />
        <el-option value="enabled" label="启用中" />
        <el-option value="disabled" label="已停用" />
      </el-select>
      <button v-if="keyword || role || status" class="link" @click="keyword = ''; role = ''; status = ''">重置</button>
      <div class="tools-end">
        <el-button type="primary" :disabled="locked" @click="edit()">
          <svg width="16" height="16" class="add-icon" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round">
            <circle cx="9" cy="7" r="3.5" /><path d="M2.5 20v-1a6.5 5 0 0 1 13 0v1zm16-13v7M15 10.5h7" />
          </svg>
          新增管理员
        </el-button>
      </div>
    </div>
    <el-table :key="page" height="100%" :scrollbar-tabindex="0" :data="rows" row-key="id" :show-header="!narrow" :empty-text="items.length ? '没有符合条件的管理员' : '暂无管理员账号'">
      <el-table-column label="管理员账号" min-width="160">
        <template #default="{ row }">
          <div class="identity">
            <span aria-hidden="true" class="avatar" :class="{ self: row.current, inactive: !row.enabled }">{{ Array.from(row.name || row.username)[0] }}</span>
            <div>
              <b>{{ row.name }}</b> <small v-if="row.current">当前账号</small>
              <div class="mono">{{ row.username }}</div>
            </div>
          </div>
          <div v-if="narrow" class="details">
            <span>{{ phone(row.phone) }}</span>
            <span>{{ roleMap.get(row.role)?.name ?? row.role }}</span>
            <span class="state" :class="{ inactive: !row.enabled }">{{ row.enabled ? '启用中' : '已停用' }}</span>
            <small>最近登录　{{ lastLogin(row.lastLoginAt) }}</small>
          </div>
        </template>
      </el-table-column>
      <template v-if="!narrow">
        <el-table-column label="手机号" min-width="128">
          <template #default="{ row }">{{ phone(row.phone) }}</template>
        </el-table-column>
        <el-table-column label="角色" min-width="120">
          <template #default="{ row }">
            <el-tooltip :content="roleScope(row.role)" placement="top" :show-after="150" :popper-style="{ maxWidth: '300px' }">
              <span tabindex="0" class="role" :class="{ super: row.role === 'SUPER_ADMIN' }">{{ roleMap.get(row.role)?.name ?? row.role }}</span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="状态" min-width="92">
          <template #default="{ row }">
            <span class="state" :class="{ inactive: !row.enabled }">{{ row.enabled ? '启用中' : '已停用' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="最近登录" min-width="148">
          <template #default="{ row }">{{ lastLogin(row.lastLoginAt) }}</template>
        </el-table-column>
      </template>
      <el-table-column label="操作" align="right" :fixed="narrow ? false : 'right'" :width="narrow ? 94 : 188">
        <template #default="{ row }">
          <div class="actions">
            <button :disabled="locked" class="link" @click="edit(row)">编辑</button>
            <button v-if="passwordButton(row)" :disabled="locked" class="link password-action"
                    @click="emit('password', row)">{{ passwordButton(row) }}</button>
            <small v-else-if="isManaged(row)">系统托管</small>
            <small v-else-if="row.current && !row.hasPassword">请其他超级管理员设置密码</small>
            <button v-if="canChangeAccess(row)" :disabled="locked" class="link" :class="{ stop: row.enabled }" @click="toggle(row)">{{ row.enabled ? '停用' : '启用' }}</button>
          </div>
        </template>
      </el-table-column>
    </el-table>
    <div class="foot">
      <span>显示第 {{ filtered.length ? offset + 1 : 0 }}–{{ offset + rows.length }} 条，共 {{ filtered.length }} 条管理员账号</span>
      <el-pagination v-model:current-page="page" :page-size="pageSize" :total="filtered.length" :pager-count="5"
                     layout="prev, pager, next" prev-text="上一页" next-text="下一页" size="small" background />
    </div>
    <AdministratorEditor v-if="dialog" :person="editing" :busy="busy" :roles="roles"
                         @saved="saved" @close="dialog = false" />
  </section>
</template>

<style scoped>
.password-action { font-weight: 600 }
.actions .link { white-space: nowrap }
.add-icon { margin-right: 6px }
.avatar.self { color: #fff; background: var(--blue) }
.avatar.inactive { color: #66788c; background: #dbe2eb }
.identity .mono { color: var(--mute) }
.role, .state { display: inline-flex; gap: 5px; align-items: center; color: #485a75; background: #f1f5fa; padding: 0 7px; border-radius: 5px; white-space: nowrap; font-size: 12px }
.role.super { background: var(--tint); color: var(--blue) }
.state { color: #047259; background: #e9faf3; border-radius: 12px }
.state::before { content: ''; width: 6px; height: 6px; border-radius: 50%; background: currentColor }
.state.inactive { color: #bd3434; background: #fff0ef }
.actions { display: flex; align-items: center; justify-content: flex-end; gap: 12px; flex-wrap: wrap }
.stop { color: #475b73 }
.stop:hover { color: #b44242 }
.details { display: flex; flex-wrap: wrap; align-items: center; margin-top: 6px; gap: 4px 12px; font-size: 12px }
@media (max-width:640px) {
  .list-tools .el-input { width: 100% }
  .list-tools .el-select { width: 106px }
  .actions { flex-direction: column; gap: 4px; align-items: flex-end }
}
</style>
