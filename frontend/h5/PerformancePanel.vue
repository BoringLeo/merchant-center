<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { Icon as VanIcon, List as VanList, PullRefresh as VanPullRefresh } from 'vant'
import type { Performance, PerformanceFilters, PerformanceType, Portal } from './api'
import { messageOf } from './api'
import PortalIcon from './PortalIcon.vue'
import HistoryFilters from './PerformanceFilters.vue'

const emit = defineEmits<{
  (event: 'back' | 'more'): void
  (event: 'select', type: PerformanceType): void
}>()
const props = defineProps<{ api: Portal; archive: boolean; type: PerformanceType }>()
const isFriend = computed(() => props.type === 'friend')
const eventName = computed(() => isFriend.value ? '添加' : '入群')
const title = computed(() => isFriend.value ? '有效好友明细' : '在群商家明细')
const recordScroller = ref<HTMLElement>()
const result = ref<Performance>()
const summary = computed(() => result.value?.summary)
const loading = ref(false)
const pulling = ref(false)
const errorText = ref('')
const filters = ref<PerformanceFilters>()
const filtered = computed(() => filters.value && Object.values(filters.value).some(Boolean))
const seen = new Set<string>()
let revision = 0

const clock = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
})

function formatTime(value: string) {
  if (!value) return '—'
  let time = value.replace('T', ' ').slice(0, 16)
  if (/(Z|[+-]\d\d:?\d\d)$/i.test(value)) {
    const date = new Date(value)
    if (!Number.isNaN(date.getTime())) time = clock.format(date)
  }
  return props.archive ? time : time.slice(11)
}

async function load(append = false) {
  const previous = append ? result.value : undefined
  if (append && (loading.value || !previous?.hasMore)) return
  const current = ++revision
  loading.value = true
  errorText.value = ''
  if (!previous) {
    if (recordScroller.value) recordScroller.value.scrollTop = 0
    seen.clear()
    result.value = undefined
  }
  try {
    const data = await props.api.performance(
      props.type, filters.value, previous ? previous.page + 1 : 1, previous?.nextCursor,
    )
    if (current !== revision || props.api.signal.aborted) return
    const fresh = data.items.filter(item => {
      if (seen.has(item.recordId)) return false
      seen.add(item.recordId)
      return true
    })
    const items = previous?.items ?? []
    items.push(...fresh)
    result.value = { ...data, items }
  } catch (error) {
    if (current === revision && !props.api.signal.aborted) errorText.value = messageOf(error)
  } finally {
    if (current === revision) {
      loading.value = false
      pulling.value = false
    }
  }
}

function apply(filtersToApply?: PerformanceFilters) {
  filters.value = filtersToApply
  void load()
}

watch(() => [props.archive, props.type], () => {
  apply(props.archive ? { keyword: '', startDate: '', endDate: '' } : undefined)
}, { immediate: true })
onUnmounted(() => { revision++ })
</script>

<template>
  <section :id="archive ? 'performance-history' : 'results'" class="performance-panel" aria-labelledby="result-heading">
    <header class="page-bar">
      <button :id="archive ? 'back-to-results' : 'nav-work'" @click="emit('back')"><PortalIcon name="back" />返回</button>
      <h1 id="result-heading">{{ archive ? title : '推广明细' }}</h1>
      <button id="refresh" aria-label="刷新" :disabled="loading" @click="load()">
        <PortalIcon name="refresh" />
      </button>
    </header>
    <HistoryFilters v-if="archive" :event-name="eventName" @apply="apply" />
    <template v-else>
      <div class="segmented" role="group" aria-label="明细类型">
        <button id="friends" :aria-pressed="isFriend" @click="emit('select', 'friend')">
          <PortalIcon name="chat" />有效好友
        </button>
        <button id="joined" :aria-pressed="!isFriend" @click="emit('select', 'joined')">
          <PortalIcon name="people" />当前在群
        </button>
      </div>
      <section class="metrics" aria-label="推广概览" aria-live="polite">
        <div class="metric today">
          <h2><PortalIcon name="person-add" />今日{{ isFriend ? '添加好友' : '入群人数' }}</h2>
          <strong v-show="isFriend" id="ft">{{ summary?.friendToday ?? '—' }}</strong>
          <strong v-show="!isFriend" id="jt">{{ summary?.joinedToday ?? '—' }}</strong>
          <small>{{ isFriend ? '仅计仍为好友的商家' : '仅计仍在群的商家' }}</small>
          <PortalIcon name="person-add" />
        </div>
        <div class="metric total">
          <h2><PortalIcon name="people" />当前{{ isFriend ? '好友' : '在群' }}人数</h2>
          <strong v-show="isFriend" id="fa">{{ summary?.friendTotal ?? '—' }}</strong>
          <strong v-show="!isFriend" id="ja">{{ summary?.joinedTotal ?? '—' }}</strong>
          <small>全部日期，按商家去重</small>
          <PortalIcon name="chart" />
        </div>
      </section>
    </template>
    <section class="card detail">
      <div v-if="!archive" class="section-head">
        <h2><PortalIcon name="records" />{{ title }}</h2>
        <button id="view-history" @click="emit('more')">查看全部<VanIcon name="arrow" /></button>
      </div>
      <div class="record-labels" aria-live="polite">
        <span>{{ archive ? (filtered ? '筛选结果' : '全部记录') : '今日记录' }}<template v-if="result"> · 共 {{ result.total }} 条</template></span>
        <span>{{ eventName }}时间（北京时间）</span>
      </div>
      <div ref="recordScroller" class="record-scroll" role="region" aria-label="推广记录列表" tabindex="0">
        <VanPullRefresh v-model="pulling" :disabled="loading" @refresh="load()">
          <VanList :scroller="recordScroller" :loading="loading" :disabled="pulling || !!errorText" :finished="result?.hasMore === false"
                   :offset="160" loading-text="正在读取…" :finished-text="result?.items.length ? '已加载全部记录' : ''"
                   @load="load(true)">
            <ul v-if="result?.items.length" id="entries" class="entries">
              <li v-for="item in result.items" :key="item.recordId">
                <span class="record-avatar" aria-hidden="true">{{ item.industryName?.slice(0, 1) || '商' }}</span>
                <div>
                  <strong>{{ item.merchantName || item.merchantLabel }}</strong>
                  <span>{{ item.industryName }}</span>
                </div>
                <time :datetime="item.occurredAt.replace(' ', 'T')">{{ formatTime(item.occurredAt) }}</time>
              </li>
            </ul>
            <p v-else-if="result && !errorText" id="empty" class="status">
              <PortalIcon name="records" />
              {{ filtered ? '没有符合筛选条件的记录' : (archive ? '' : '今日') + (isFriend ? '暂无有效好友' : '暂无有效入群记录') }}
            </p>
          </VanList>
          <p v-if="errorText" class="status" role="alert">
            {{ errorText }}
            <button class="link" @click="load(!!result)">重试</button>
          </p>
        </VanPullRefresh>
      </div>
    </section>
  </section>
</template>

<style scoped>
.performance-panel, .detail {
  display: flex;
  flex-direction: column;
}
.performance-panel { height: 100%; }
.performance-panel > :not(.detail), .detail > :not(.record-scroll) { flex: none; }
.detail, .record-scroll { flex: 1; min-height: 0; }
.detail { overflow: hidden; }
.record-scroll {
  overflow-y: auto;
  overscroll-behavior-y: contain;
  outline-offset: -3px;
}
/* 空列表也要铺满可下拉区域，长列表由同一个外层容器滚动。 */
.van-pull-refresh { display: flex; flex-direction: column; min-height: 100%; }
:deep(.van-pull-refresh__track) { flex: 1 0 auto; height: auto; }
.page-bar {
  margin-inline: -8px;
  padding-inline: 8px;
  background: linear-gradient(100deg, #e8f2ffeb, #dceeffed);
  backdrop-filter: blur(12px);
  border-radius: 0 0 13px 13px;
}
.page-bar h1 { white-space: nowrap; }
.segmented { margin-block: 12px 14px; }
.metrics { margin-bottom: 14px; }
.metric small { display: block; color: var(--muted); font-size: 12px; margin-top: 5px; }
.metric > .portal-icon { bottom: 35px; }
.metric strong { position: relative; z-index: 1; }
.detail .section-head { padding-block: 6px; flex-wrap: wrap; }
#view-history { gap: 3px; color: var(--blue); font-size: 13px; min-height: 44px; font-weight: 600; }
.record-labels {
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 4px;
  padding: 10px 15px;
  color: var(--muted);
  font-size: 12px;
  background: #f5f9ff;
}
.record-labels:first-child { border-radius: 17px 17px 0 0; }
.record-labels span:first-child { color: #24589b; font-weight: 600; }
.entries time { white-space: pre-line; max-width: 78px; font-variant-numeric: tabular-nums; }
:deep(.van-list__finished-text) { font-size: 12px; color: var(--muted); border-top: 1px solid var(--line); }
#empty { padding-block: 36px; }
#empty .portal-icon { display: block; width: 36px; height: 36px; margin: 0 auto 10px; color: #91b7ea; }
@media (max-width: 374px) {
  .record-labels { padding-inline: 10px; }
  .metric small { font-size: 11px; }
  .page-bar h1 { font-size: 17px; }
}
@media (max-height: 490px) {
  .page-bar { height: 44px; }
  .segmented { margin-block: 4px; padding: 2px; }
  .segmented button { min-height: 36px; }
  .metrics { margin-bottom: 5px; padding: 3px; }
  .metric { padding-block: 4px; }
  .metric strong { margin-top: 0; font-size: 22px; }
  .metric small { margin-top: 0; }
  .metric > .portal-icon { bottom: 16px; }
  .detail .section-head { padding-block: 0; }
  .record-labels { padding-block: 4px; }
}
</style>
