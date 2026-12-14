<script setup lang="ts">
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { errorMessage, request } from '../api'
import { num } from '../format'
import type { PromoterDetails, StaffOption } from '../models'
import { useNarrowScreen } from '../useNarrowScreen'
import { usePromoterPage, minute, phoneText, type Account, type Page } from './usePromoterPage'
import PromoterPagination from './PromoterPagination.vue'

interface Detail {
  merchant: string
  merchantName: string | null
  staff: string
  groupId: string
  at: string
}
interface Results extends Page<Detail> {
  friends: number
  joined: number
}

const props = defineProps<{ account: Account; refreshKey?: number }>()
defineEmits<{ back: [] }>()
const id = encodeURIComponent(props.account.id)
const narrow = useNarrowScreen()
const type = ref<'friend' | 'joined'>('friend')
const friend = computed(() => type.value === 'friend')
const { data, keyword, error, busy, load, refresh, move } = usePromoterPage<Results>(
  'promoter-accounts/' + id + '/performance', () => ({ type: type.value }),
)
watch(() => props.refreshKey, refresh)
function select(next: 'friend' | 'joined') {
  if (type.value === next) return
  type.value = next
  data.value = undefined
  if (keyword.value) keyword.value = ''
  else void load()
}

const staffNames = shallowRef(new Map<string, string>())
const directory = new AbortController()
request<StaffOption[]>('staff-options', { signal: directory.signal }).then(rows => {
  staffNames.value = new Map(rows.map(staff => [staff.id, staff.name]))
}).catch(() => { /* The saved staff account remains visible if the directory is unavailable. */ })

const channelsOpen = ref(false)
const details = shallowRef<PromoterDetails>()
const channelsError = ref('')
let pending: AbortController | undefined
async function channels() {
  pending?.abort()
  pending = new AbortController()
  const { signal } = pending
  channelsOpen.value = true
  details.value = undefined
  channelsError.value = ''
  try {
    const reply = await request<PromoterDetails>('promoters/' + id, { signal })
    if (!signal.aborted) details.value = reply
  } catch (reason) {
    if (!signal.aborted) channelsError.value = errorMessage(reason)
  }
}
onBeforeUnmount(() => { pending?.abort(); directory.abort() })
</script>

<template>
  <header class="pagehead performance-head">
    <div class="row">
      <el-button @click="$emit('back')">← 返回</el-button>
      <div class="heading">
        <h1 id="title">{{ account.name || account.id }} · 推广明细</h1>
        <small>账号：{{ account.id }}　手机号：{{ phoneText(account.phone) }}</small>
      </div>
    </div>
    <div class="row tools">
      <button class="link promoter-detail" @click="channels">渠道记录</button>
      <el-button id="refresh" circle title="刷新" aria-label="刷新" :loading="busy" @click="refresh">
        <svg v-if="!busy" aria-hidden="true" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
          <path d="M20 11a8 8 0 1 0-2 7 M20 4v7h-7"/>
        </svg>
      </el-button>
    </div>
  </header>
  <section class="panel performance">
    <div class="type-tabs">
      <button :aria-pressed="friend" @click="select('friend')">加企微 <b v-if="data">{{ num(data.friends) }}</b></button>
      <button :aria-pressed="!friend" @click="select('joined')">进群 <b v-if="data">{{ num(data.joined) }}</b></button>
    </div>
    <div class="list-tools">
      <el-input v-model="keyword" type="search" aria-label="搜索微信昵称" :maxlength="128"
                :placeholder="friend ? '搜索加企微人员微信昵称' : '搜索进群人员微信昵称'" clearable @keyup.enter="load()">
        <template #prefix>
          <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
            <circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/>
          </svg>
        </template>
      </el-input>
      <span v-if="data" class="tools-end">
        {{ friend ? '累计添加企微' : '累计进群' }} <strong>{{ num(friend ? data.friends : data.joined) }}</strong> 人
      </span>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }} <button class="link" @click="load()">重试</button></p>
    <el-table :key="String(data?.page) + friend" height="100%" :scrollbar-tabindex="0" v-else v-loading="busy" :data="data?.items || []" :show-header="!narrow"
              :empty-text="busy ? '加载中' : keyword ? '没有符合条件的微信昵称' : friend ? '暂无加企微记录' : '暂无进群记录'">
      <el-table-column label="微信昵称" min-width="185">
        <template #default="{ row }">
          <div class="identity">
            <span class="avatar" aria-hidden="true">{{ row.merchantName ? Array.from(row.merchantName)[0] : '商' }}</span>
            <span>{{ row.merchantName || '商家 ' + row.merchant }}</span>
          </div>
          <div v-if="narrow" class="record">
            <span>添加企微账号　{{ staffNames.get(row.staff) || row.staff }}</span>
            <span v-if="!friend">客户群　{{ row.groupId }}</span>
            <span>{{ friend ? '添加时间' : '进群时间' }}　{{ minute(row.at) }}</span>
          </div>
        </template>
      </el-table-column>
      <template v-if="!narrow">
        <el-table-column label="添加企微账号" min-width="140">
          <template #default="{ row }">{{ staffNames.get(row.staff) || row.staff }}</template>
        </el-table-column>
        <el-table-column v-if="!friend" label="客户群" prop="groupId" min-width="130" />
        <el-table-column :label="friend ? '添加时间' : '进群时间'" align="right" min-width="156">
          <template #default="{ row }"><span class="muted">{{ minute(row.at) }}</span></template>
        </el-table-column>
      </template>
    </el-table>
    <PromoterPagination v-if="data" :data="data" :busy="busy" :label="friend ? '加企微记录' : '进群记录'" @move="move" />
  </section>
  <el-dialog v-model="channelsOpen" :title="'渠道记录 · ' + (account.name || account.id)"
             width="min(780px, 94vw)" @close="pending?.abort()">
    <template v-if="details">
      <p class="status-note">累计领码 {{ num(details.promoter.claims) }} 次 · 共 {{ num(details.promoter.channels) }} 个渠道 · 最近 50 条</p>
      <el-table :data="details.channels" size="small" max-height="min(400px, 55dvh)" empty-text="暂无渠道记录">
        <el-table-column prop="key" label="渠道" min-width="145" />
        <el-table-column prop="industry" label="行业" min-width="82" />
        <el-table-column label="接待客服" min-width="105">
          <template #default="{ row }">{{ staffNames.get(row.staff) || row.staff }}</template>
        </el-table-column>
        <el-table-column prop="groupId" label="客户群" min-width="100" />
        <el-table-column label="创建时间" width="150">
          <template #default="{ row }">{{ minute(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
    </template>
    <p v-else-if="channelsError" class="error" role="alert">{{ channelsError }}</p>
    <el-skeleton v-else animated :rows="4" />
  </el-dialog>
</template>

<style scoped>
.heading { overflow-wrap: anywhere; min-width: 0 }
.performance-head .row { min-width: 0 }
.performance-head .tools { flex-shrink: 0 }
.type-tabs { border-bottom: 1px solid var(--line); margin-bottom: 20px }
.type-tabs b { background: var(--bg); border-radius: 18px; padding: 1px 7px; font-size: 12px }
.type-tabs [aria-pressed="true"] b { background: var(--tint) }
.tools-end { font-size: 13px }
.tools-end strong { color: var(--blue) }
.performance .list-tools .el-input { width: min(320px, 100%) }
.record { margin-top: 8px }
.status-note { margin-bottom: 10px }
</style>
