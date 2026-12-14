<script setup lang="ts">
import { computed, ref, shallowRef, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { errorMessage, request, session } from '../api'
import { useNarrowScreen } from '../useNarrowScreen'
import { usePromoterPage, minute, phoneText, type Account, type Page } from '../components/usePromoterPage'
import { phoneDigits, pasteDigits, promoterFields, promoterIssue } from '../promoterEdit'
import PromoterPagination from '../components/PromoterPagination.vue'
import PromoterPerformance from '../components/PromoterPerformance.vue'

const props = defineProps<{ refreshKey?: number }>()
const emit = defineEmits<{ 'detail-title': [title: string] }>()
const status = ref('')
const { data, keyword, error, busy, load, refresh, move } = usePromoterPage<Page<Account>>(
  'promoter-accounts/search', () => ({ status: status.value }),
)
const account = shallowRef<Account>()
const narrow = useNarrowScreen()
const readOnly = computed(() => !session.value?.csrfToken)
const selected = shallowRef<Account>()
const editing = ref(false)
const name = ref('')
const phone = ref('')
const enabled = ref(false)
const saving = ref(false)
const saveError = ref('')
const verb = computed(() => selected.value?.enabled ? '停用' : '启用')

watch(status, () => load())
watch(() => props.refreshKey, () => { if (!account.value) void refresh() })

function view(row?: Account) {
  account.value = row
  emit('detail-title', row ? (row.name || row.id) + ' · 推广明细' : '')
}

function open(row: Account, edit: boolean) {
  selected.value = row
  editing.value = edit
  name.value = row.name
  phone.value = row.phone || ''
  enabled.value = row.enabled
  saveError.value = ''
}

function pastePhone(event: ClipboardEvent) {
  const field = event.target as HTMLInputElement
  const start = field.selectionStart ?? phone.value.length
  const end = field.selectionEnd ?? start
  phone.value = pasteDigits(phone.value, start, end, event.clipboardData?.getData('text') ?? '')
  saveError.value = ''
}

async function save() {
  const row = selected.value
  if (!row || saving.value || readOnly.value) return
  saving.value = true
  saveError.value = ''
  try {
    const id = encodeURIComponent(row.id)
    if (editing.value) {
      saveError.value = promoterIssue(name.value, phone.value)
      if (saveError.value) return
      const body = promoterFields(row, name.value, phone.value, enabled.value)
      await request('promoter-accounts/' + id, { method: 'PATCH', body })
      ElMessage.success('地推人员账号已更新')
    } else {
      await request('promoters/' + id, { method: 'PATCH', body: { enabled: !row.enabled } })
      ElMessage.success('已' + verb.value + '地推人员账号')
    }
    selected.value = undefined
    await refresh()
  } catch (reason) {
    saveError.value = errorMessage(reason)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <PromoterPerformance v-if="account" :account="account" :refresh-key="refreshKey" @back="view()" />
  <section v-else class="panel promoters">
    <div class="list-tools">
      <el-input v-model="keyword" type="search" aria-label="搜索账号名或手机号" placeholder="搜索账号名或手机号"
                :maxlength="128" clearable @keyup.enter="load()">
        <template #prefix>
          <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
            <circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/>
          </svg>
        </template>
      </el-input>
      <el-select v-model="status" aria-label="启停状态" placeholder="全部状态">
        <el-option value="" label="全部状态" />
        <el-option value="enabled" label="启用中" />
        <el-option value="disabled" label="已停用" />
      </el-select>
      <button v-if="keyword || status" class="link" @click="keyword = ''; status = ''">重置</button>
      <small v-if="readOnly" class="tools-end">只读</small>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }} <button class="link" @click="load()">重试</button></p>
    <el-table :key="data?.page" height="100%" :scrollbar-tabindex="0" v-else v-loading="busy" :data="data?.items || []" row-key="id" :show-header="!narrow"
              :empty-text="busy ? '加载中' : keyword || status ? '没有符合条件的账号' : '暂无地推人员账号'">
      <el-table-column label="地推账号名" min-width="165">
        <template #default="{ row }">
          <div class="identity">
            <span class="avatar" :class="{ inactive: !row.enabled }" aria-hidden="true">{{ Array.from(row.name || row.id)[0] }}</span>
            <div>
              <b>{{ row.name || '未命名' }}</b>
              <div class="muted">{{ row.id }}</div>
            </div>
            <span v-if="narrow" class="state" :class="{ stopped: !row.enabled }">{{ row.enabled ? '启用中' : '已停用' }}</span>
          </div>
          <div v-if="narrow" class="record">
            <span>手机号　{{ phoneText(row.phone) }}</span>
            <span>最近登录　{{ minute(row.lastLoginAt) }}</span>
            <div class="row">
              <button class="link promoter-conversions" @click="view(row)">推广明细</button>
              <button class="link edit" :disabled="readOnly" @click="open(row, true)">编辑</button>
              <button class="link toggle" :disabled="readOnly" @click="open(row, false)">{{ row.enabled ? '停用' : '启用' }}</button>
            </div>
          </div>
        </template>
      </el-table-column>
      <template v-if="!narrow">
        <el-table-column label="手机号" min-width="130">
          <template #default="{ row }">{{ phoneText(row.phone) }}</template>
        </el-table-column>
        <el-table-column label="状态" min-width="96">
          <template #default="{ row }">
            <span class="state" :class="{ stopped: !row.enabled }">{{ row.enabled ? '启用中' : '已停用' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="最近登录" min-width="154">
          <template #default="{ row }"><span class="muted">{{ minute(row.lastLoginAt) }}</span></template>
        </el-table-column>
        <el-table-column label="操作" align="right" width="191">
          <template #default="{ row }">
            <div class="row actions">
              <button class="link promoter-conversions" @click="view(row)">推广明细</button>
              <button class="link edit" :disabled="readOnly" @click="open(row, true)">编辑</button>
              <button class="link toggle" :class="{ enable: !row.enabled }" :disabled="readOnly" @click="open(row, false)">
                {{ row.enabled ? '停用' : '启用' }}
              </button>
            </div>
          </template>
        </el-table-column>
      </template>
    </el-table>
    <PromoterPagination v-if="data" :data="data" :busy="busy" label="账号" @move="move" />
  </section>
  <el-dialog v-if="selected" :model-value="true" :title="(editing ? '编辑' : verb) + '地推人员账号'"
             width="min(440px, 94vw)" :show-close="!saving" :close-on-click-modal="!editing && !saving"
             :close-on-press-escape="!saving" @close="selected = undefined">
    <template v-if="editing">
      <div class="account-field">
        <label for="promoterName"><span class="required" aria-hidden="true">*</span>地推账号名</label>
        <el-input id="promoterName" v-model="name" :maxlength="128" clearable aria-required="true"
                  :disabled="saving" placeholder="请输入地推账号名" @keyup.enter="save" @input="saveError = ''" />
      </div>
      <div class="account-field">
        <label for="promoterPhone">手机号</label>
        <el-input id="promoterPhone" v-model="phone" type="tel" inputmode="numeric" pattern="[0-9]*" :maxlength="11"
                  clearable autocomplete="off" :formatter="phoneDigits" :parser="phoneDigits" @paste.prevent="pastePhone"
                  :disabled="saving" placeholder="请输入 11 位手机号" @keyup.enter="save" @input="saveError = ''" />
        <small v-if="selected.phone && !phone">保存后将清空原手机号。</small>
      </div>
      <div class="account-field">
        <label for="promoterEnabled">账号状态</label>
        <el-switch id="promoterEnabled" v-model="enabled" aria-label="启用地推人员账号" :disabled="saving" />
        <span class="switch-label">{{ enabled ? '启用中' : '已停用' }}</span>
        <small v-if="selected.enabled && !enabled">停用后无法登录 H5 和领取新码，历史业绩仍可查看。</small>
      </div>
    </template>
    <template v-else>
      <p class="account-name">{{ selected.name || '未命名' }}（{{ selected.id }}）</p>
      <p>{{ selected.enabled ? '停用后无法登录 H5 和领取新码，历史业绩仍可查看。' : '启用后可再次登录 H5 领码。' }}</p>
    </template>
    <p v-if="saveError" class="error" role="alert">{{ saveError }}</p>
    <template #footer>
      <el-button :disabled="saving" @click="selected = undefined">取消</el-button>
      <el-button :id="editing ? 'savePhone' : 'confirmToggle'" :type="editing || !selected.enabled ? 'primary' : 'danger'"
                 :loading="saving" @click="save">{{ editing ? '保存' : '确认' + verb }}</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.promoters .actions { justify-content: flex-end; gap: 16px }
.edit, .toggle { color: var(--ink) }
.enable { color: #047760 }
.avatar.inactive { background: #e2e8f0; color: #66758c }
.state { display: inline-flex; align-items: center; gap: 6px; padding: 1px 8px; border-radius: 18px; font-size: 12px; background: #e8faf3; color: #047760; flex: none }
.state::before { content: ''; border-radius: 50%; width: 6px; height: 6px; background: currentColor }
.state.stopped { background: #fff0f1; color: #b6353d }
.record { margin-top: 10px }
.account-name { font-weight: 600; margin-bottom: 14px; overflow-wrap: anywhere }
.account-field + .account-field { margin-top: 16px }
.account-field label { display: block; margin-bottom: 6px }
.account-field small { display: block; margin-top: 5px }
.required { color: var(--el-color-danger); margin-right: 4px }
.switch-label { margin-left: 8px; vertical-align: middle }
</style>
