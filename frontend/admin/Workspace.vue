<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch, watchEffect } from 'vue'
import { endSession, errorMessage, request, welcomeSettings } from './api'
import { blankConversions, blankEvents, date, services, timeRanges } from './format'
import type {
  Conversion, ConversionFilters, ConversionPage, Dashboard, Dimensions, EventFilters,
  Industry, LogRow, Page, Administrator, AdminRole, Session, WelcomeSettings,
} from './models'
import type { Promotion } from './promotions'
import Promotions from './pages/Promotions.vue'
import Administrators from './pages/Administrators.vue'
import AdministratorPassword from './components/AdministratorPassword.vue'
import { hasMenu, menuLabels, navigation, type MenuKey } from './adminMenus'
import { canChangeAccess, canChangeOwnPassword } from './administrators'
import Overview from './pages/Overview.vue'
import Monitor from './pages/Monitor.vue'
import Conversions from './pages/Conversions.vue'
import Events from './pages/Events.vue'
import Industries from './pages/Industries.vue'
import Welcome from './pages/Welcome.vue'
import Promoters from './pages/Promoters.vue'
import EventDialog from './components/EventDialog.vue'

const props = defineProps<{ user: Session }>()
const access = computed(() => navigation(props.user))
const can = (key: MenuKey) => hasMenu(props.user, key)
const displayName = computed(() => props.user.name || props.user.username)
const roleLabel = computed(() => props.user.role === 'SUPER_ADMIN' ? '超级管理员'
  : props.user.role === 'OPERATOR' ? '运营管理员' : props.user.role)
const refreshKey = ref(0)
const accountTitle = ref('')
const passwordDialog = shallowRef<Administrator | 'self'>()
const canChangePassword = computed(() => canChangeOwnPassword(props.user))
const editingWelcome = ref(false)

const pages = {
  promoters: { name: menuLabels.promoters, title: '地推人员账号管理', subtitle: '管理地推人员账号、启停状态及推广进群明细', path: 'M3 7h18v13H3z M9 7V4h6v3 M3 12h18 M10 12v3h4v-3' },
  industries: { name: menuLabels.industries, subtitle: '维护平台行业分类，供推广码配置及地推 H5 端选择', path: 'M12 3l5 8H7z M3 15h7v7H3z M21 18a3.5 3.5 0 1 1-7 0 3.5 3.5 0 1 1 7 0' },
  promotions: { name: menuLabels.promotions, subtitle: '将行业与企微客服账号绑定，配置推广话术并生成推广二维码', path: 'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h3v3h4 M14 20h2 M21 14v1 M20 20h1v1' },
  welcome: { name: menuLabels.welcome, subtitle: '查看企微客服账号状态，支持单个或批量配置话术', path: 'M3 15v-4a9 9 0 0 1 18 0v6a4 4 0 0 1-4 4h-5 M3 12h4v6H5a2 2 0 0 1-2-2z M21 12h-4v6h4' },
  accounts: { name: menuLabels.accounts, subtitle: '管理后台登录账号、密码、角色权限及启停状态', path: 'M12 2l8 3v6c0 6-5 9-8 11-3-2-8-5-8-11V5z M8 12l3 3 5-6' },
  overview: { name: menuLabels.overview },
  conversions: { name: menuLabels.conversions },
  monitor: { name: menuLabels.monitor },
  events: { name: menuLabels.events },
}
type PageName = MenuKey
type Result =
  | { kind: 'overview'; data: Dashboard; recent: Conversion[]; recentError: string }
  | { kind: 'monitor'; data: Dashboard }
  | { kind: 'conversions'; data: ConversionPage; dimensions: Dimensions }
  | { kind: 'events'; data: Page<LogRow> }
  | { kind: 'industries'; data: Industry[] }
  | { kind: 'welcome'; data: WelcomeSettings; industries: Industry[] }
  | { kind: 'promotions'; data: Promotion[]; industries: Industry[] }
  | { kind: 'accounts'; data: Administrator[]; roles: AdminRole[] }
  | { kind: 'promoters' }

const page = ref<PageName>()
const heading = computed(() => {
  if (editingWelcome.value) return { name: '配置客服话术', subtitle: '支持套用话术模板并批量应用到多个企微客服账号，避免重复维护' }
  if (!page.value) return { name: '暂无可用菜单', subtitle: '' }
  const item = pages[page.value]
  return { name: accountTitle.value || ('title' in item ? item.title : item.name), subtitle: 'subtitle' in item ? item.subtitle : '' }
})
watchEffect(() => { document.title = heading.value.name + ' · 商家赋能中心' })
function openPassword(target?: Administrator) {
  if (target && !target.current) {
    if (can('accounts') && canChangeAccess(target)) passwordDialog.value = target
  } else if (canChangePassword.value) passwordDialog.value = 'self'
}

function passwordSaved() {
  passwordDialog.value = undefined
  if (page.value === 'accounts') void load()
}

function accountAction(command: string) {
  if (command === 'logout') void signOut()
  else if (command === 'password') openPassword()
  else if (access.value.secondary.some(key => key === command)) location.hash = command
}
const result = shallowRef<Result>()
const selectedLog = shallowRef<LogRow>()
const eventFilter = ref(blankEvents())
const conversionFilter = ref(blankConversions())
const hours = ref('24')
const service = ref('all')
const auto = ref(true)
const busy = ref(false)
const error = ref('')
const offset = ref(0)
const channelDialog = ref(false)
const pinnedUntil = ref('')
let nextSnapshot = ''
const live = computed(() => !!page.value && ['overview', 'monitor', 'events'].includes(page.value))
const stamp = computed(() => {
  const snapshot = result.value
  if (snapshot?.kind === 'overview' || snapshot?.kind === 'monitor' || snapshot?.kind === 'events') return date(snapshot.data.asOf)
  return ''
})
let pending: AbortController | undefined
let timer: number

async function fetchPage(signal: AbortSignal, start: number, until: string): Promise<Result> {
  const scope = { hours: hours.value, service: service.value }
  const kind = page.value
  if (!kind || !can(kind)) throw new Error('没有当前菜单的访问权限。')
  switch (kind) {
    case 'overview': {
      const data = await request<Dashboard>('dashboard', { signal, query: { hours: scope.hours } })
      if (!can('conversions')) return { kind, data, recent: [], recentError: '' }
      try {
        const recent = await request<ConversionPage>('conversions', {
          signal, query: { hours: scope.hours, until: data.asOf },
        })
        return { kind, data, recent: recent.items.slice(0, 6), recentError: '' }
      } catch (reason) {
        return { kind, data, recent: [], recentError: errorMessage(reason) }
      }
    }
    case 'monitor':
      return { kind, data: await request<Dashboard>('dashboard', { signal, query: scope }) }
    case 'events': {
      const query = { ...scope, ...eventFilter.value, offset: start, until }
      const data = await request<Page<LogRow>>('events', { signal, query })
      return { kind, data }
    }
    case 'conversions': {
      const query = { ...conversionFilter.value, offset: start, until }
      const dimensions = start && result.value?.kind === 'conversions'
        ? result.value.dimensions
        : request<Dimensions>('conversion-options', { signal })
      const [options, data] = await Promise.all([dimensions, request<ConversionPage>('conversions', { signal, query })])
      return { kind, dimensions: options, data }
    }
    case 'industries':
      return { kind, data: await request<Industry[]>('industries', { signal }) }
    case 'welcome': {
      // Read the version before the overrides so a concurrent edit fails the version check.
      const industries = await request<Industry[]>('industries', { signal })
      return { kind, industries, data: await welcomeSettings({ signal }) }
    }
    case 'promoters':
      return { kind }
    case 'accounts': {
      const [data, roles] = await Promise.all([
        request<Administrator[]>('accounts', { signal }), request<AdminRole[]>('roles', { signal }),
      ])
      return { kind, data, roles }
    }
    case 'promotions': {
      const [industries, data] = await Promise.all([
        request<Industry[]>('industries', { signal }), request<Promotion[]>('promotions', { signal }),
      ])
      return { kind, industries, data }
    }
  }
}

// Keep the server snapshot fixed while paging, even when new callbacks arrive.
async function load(start = 0, keepSnapshot = false) {
  pending?.abort()
  if (!page.value || !can(page.value)) {
    busy.value = false
    result.value = undefined
    error.value = ''
    return
  }
  pending = new AbortController()
  const { signal } = pending
  const snapshot = result.value
  const until = keepSnapshot && (snapshot?.kind === 'events' || snapshot?.kind === 'conversions')
    ? snapshot.data.asOf
    : pinnedUntil.value
  busy.value = true
  error.value = ''
  try {
    const next = await fetchPage(signal, start, until)
    if (!signal.aborted) {
      result.value = next
      offset.value = start
    }
  } catch (reason) {
    if (!signal.aborted) error.value = errorMessage(reason)
  } finally {
    if (!signal.aborted) busy.value = false
  }
}

function navigate() {
  const hash = location.hash.slice(1)
  passwordDialog.value = undefined
  page.value = access.value.resolve(hash)
  if (hash && hash !== page.value) {
    history.replaceState(history.state, '', page.value ? '#' + page.value : location.pathname + location.search)
  }
  accountTitle.value = ''
  editingWelcome.value = false
  selectedLog.value = undefined
  channelDialog.value = false
  reloadScope(page.value === hash ? nextSnapshot : '')
  nextSnapshot = ''
}

watch(() => props.user.menus, navigate, { deep: true })

function reopen(key: PageName) {
  if (key === page.value && (accountTitle.value || editingWelcome.value)) navigate()
}

function refresh() {
  if (page.value === 'promoters') refreshKey.value++
  pinnedUntil.value = ''
  void load()
}

function reloadScope(until = '') {
  pinnedUntil.value = until
  result.value = undefined
  offset.value = 0
  void load()
}

function changePage(start: number) {
  if (!busy.value && start >= 0 && start <= 100000) void load(start, true)
}

function viewLogs(criteria: Partial<EventFilters>) {
  if (!can('events')) return
  eventFilter.value = { ...blankEvents(), ...criteria }
  if (criteria.event) {
    service.value = 'promoter-service'
    eventFilter.value.exact = 'true'
    if (result.value?.kind === 'overview') nextSnapshot = result.value.data.asOf
  }
  if (criteria.trace) service.value = 'all'
  if (page.value === 'events') navigate()
  else location.hash = 'events'
}

function viewConversions(promoter = '', type: Conversion['type'] | '' = '') {
  if (!can('conversions')) return
  if (result.value?.kind === 'overview') nextSnapshot = result.value.data.asOf
  conversionFilter.value = { ...blankConversions(promoter ? '720' : hours.value), promoter, type }
  location.hash = 'conversions'
}

async function searchEvents(filters: EventFilters) {
  pinnedUntil.value = ''
  const previous = eventFilter.value
  eventFilter.value = filters
  await load()
  if (error.value && page.value === 'events') eventFilter.value = previous
}

async function searchConversions(filters: ConversionFilters) {
  pinnedUntil.value = ''
  const previous = conversionFilter.value
  conversionFilter.value = filters
  await load()
  if (error.value && page.value === 'conversions') conversionFilter.value = previous
}

async function signOut() {
  try {
    await request('logout', { method: 'POST', body: {} })
    endSession()
  } catch (reason) {
    error.value = errorMessage(reason)
  }
}

onMounted(() => {
  navigate()
  window.addEventListener('hashchange', navigate)
  timer = window.setInterval(() => {
    if (!passwordDialog.value && live.value && auto.value && !busy.value && !offset.value && !selectedLog.value && !channelDialog.value && !pinnedUntil.value && !document.hidden) {
      void load()
    }
  }, 15000)
})

onBeforeUnmount(() => {
  window.removeEventListener('hashchange', navigate)
  window.clearInterval(timer)
  pending?.abort()
})
</script>

<template>
  <div id="shell" class="shell">
    <aside>
      <div class="wordmark">
        <span class="mark brand-store" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round">
            <path d="M4 10v10h16V10 M4 4h16l2 6a3 3 0 0 1-5 2 4 4 0 0 1-5 0 4 4 0 0 1-5 0 3 3 0 0 1-5-2z M9 20v-5h6v5"/>
          </svg>
        </span>
        <span>商家赋能中心<small>运营管理后台</small></span>
      </div>
      <nav aria-label="运营导航">
        <a v-for="key in access.primary" :key="key" @click="reopen(key)" :href="'#' + key" :class="{ active: page === key }" :aria-current="page === key ? 'page' : undefined">
          <svg aria-hidden="true" width="17" height="17" viewBox="0 0 24 24" fill="none"
               stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
            <path :d="pages[key].path" />
          </svg>
          {{ pages[key].name }}
        </a>
      </nav>
      <el-dropdown class="account" trigger="click" placement="top-start" @command="accountAction">
        <button class="account-menu" type="button" aria-label="账号与更多功能">
          <span class="avatar" aria-hidden="true">{{ displayName.slice(0,1) }}</span>
          <span><b>{{ displayName }}</b><small>{{ roleLabel }}</small></span>
          <svg width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor" aria-hidden="true"><path d="m4 6 4 4 4-4"/></svg>
        </button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item v-for="key in access.secondary" :key="key" :command="key">{{ pages[key].name }}</el-dropdown-item>
            <el-dropdown-item v-if="canChangePassword" divided command="password">修改密码</el-dropdown-item>
            <el-dropdown-item id="logout" :divided="!canChangePassword" command="logout">退出登录</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </aside>
    <main id="stage">
      <header v-if="!accountTitle" class="pagehead">
        <div>
          <h1 id="title">{{ heading.name }}</h1>
          <p v-if="heading.subtitle" class="page-subtitle">{{ heading.subtitle }}</p>
        </div>
        <div class="update">
          <el-button v-if="page && !editingWelcome" id="refresh" circle aria-label="刷新" title="刷新" :loading="busy" @click="refresh">
            <svg v-if="!busy" aria-hidden="true" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path d="M20 11a8 8 0 1 0-2 7 M20 4v7h-7"/>
            </svg>
          </el-button>
          <el-checkbox v-if="live && !pinnedUntil" id="auto" v-model="auto" :disabled="Boolean(offset)">
            {{ offset ? '翻页已暂停' : '自动刷新' }}
          </el-checkbox>
        </div>
      </header>
      <div v-if="live" id="scope" class="filters">
        <label>时间范围
          <el-select id="hours" v-model="hours" @change="reloadScope()">
            <el-option v-for="range in timeRanges" :key="range.value" v-bind="range" />
          </el-select>
        </label>
        <label v-if="page !== 'overview'">服务来源
          <el-select id="service" v-model="service" @change="reloadScope()">
            <el-option v-for="(label, key) in services" :key="key" :value="key" :label="label" />
          </el-select>
        </label>
        <small v-if="stamp" id="stamp">数据截至 {{ stamp }} · 北京时间</small>
      </div>
      <div v-if="pinnedUntil" class="panelhead">
        <small>沿用运营总览截至 {{ date(pinnedUntil) }} 的统计范围，点击刷新可查看最新数据。</small>
        <a v-if="can('overview')" class="link" href="#overview">返回总览</a>
      </div>
      <div v-if="error" id="status" class="error" role="alert">
        {{ error }}
        <button class="link" :disabled="busy" @click="load()">重新加载</button>
      </div>
      <div id="content" :aria-busy="busy">
        <section v-if="!page" class="panel empty">当前账号没有可用菜单，请联系超级管理员。</section>
        <Overview v-else-if="result?.kind === 'overview'" :data="result.data" :recent="result.recent" :recent-error="result.recentError"
                  :hours="hours" :can-inspect="can('events')" :can-convert="can('conversions')" @dialog="channelDialog = $event"
                  @conversions="viewConversions('', $event)" @event="viewLogs({ event: $event })" />
        <Monitor v-else-if="result?.kind === 'monitor'" :data="result.data" :hours="Number(hours)" :service="service" :can-inspect="can('events')"
                 @detail="selectedLog = $event" @logs="viewLogs({})" />
        <Events v-else-if="result?.kind === 'events'" :data="result.data" :filters="eventFilter"
                :offset="offset" :busy="busy" @search="searchEvents" @move="changePage" @detail="selectedLog = $event" />
        <Conversions v-else-if="result?.kind === 'conversions'" :data="result.data" :dimensions="result.dimensions"
                     :filters="conversionFilter" :can-view-promoters="can('promoters')" :offset="offset" :busy="busy" @search="searchConversions" @move="changePage" />
        <Industries v-else-if="result?.kind === 'industries'" :items="result.data" :busy="busy" @saved="load()" />
        <Promotions v-else-if="result?.kind === 'promotions'" :items="result.data" :industries="result.industries" :busy="busy" @saved="load()" />
        <Administrators v-else-if="result?.kind === 'accounts'" :items="result.data" :roles="result.roles" :busy="busy"
                        @saved="load()" @password="openPassword" />
        <Welcome v-else-if="result?.kind === 'welcome'" :items="result.industries" :data="result.data"
                 :busy="busy || Boolean(error)" @editing="editingWelcome = $event" @saved="load()" />
        <Promoters v-else-if="result?.kind === 'promoters'" :refresh-key="refreshKey" @detail-title="accountTitle = $event" />
        <el-skeleton v-else-if="busy" class="panel" :rows="5" animated />
      </div>
    </main>
    <AdministratorPassword v-if="passwordDialog" :target="passwordDialog === 'self' ? undefined : passwordDialog"
                           @saved="passwordSaved" @close="passwordDialog = undefined" />
    <EventDialog v-if="selectedLog && can('events')" :log="selectedLog" @close="selectedLog = undefined"
                 @trace="viewLogs({ trace: $event })" />
  </div>
</template>
