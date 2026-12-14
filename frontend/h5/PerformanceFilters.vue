<script setup lang="ts">
import { computed, ref } from 'vue'
import { Button as VanButton, Calendar as VanCalendar, Icon as VanIcon } from 'vant'
import type { CalendarInstance } from 'vant'
import type { PerformanceFilters } from './api'

defineProps<{ eventName: string }>()
const emit = defineEmits<{ (event: 'apply', filters: PerformanceFilters): void }>()
const keyword = ref('')
const keywordInput = ref<HTMLInputElement>()
const calendar = ref<CalendarInstance>()
const showCalendar = ref(false)
const range = ref<Date[] | null>(null)
const pending = ref<Date[]>([])
const minDate = new Date(1000, 0, 1) // 与接口支持的最早日期一致
const today = ref(beijingToday())
const rangeText = computed(() => range.value ? describe(range.value) : '不限')
const confirmHint = computed(() => pending.value.length ? '请选择结束日期，选单日可再点一次' : '请选择开始日期')

// Vant 用本地年月日表示日历格。只把当前时刻换算到北京时间，所选日期直接按格子上的年月日提交。
function beijingToday() {
  const now = new Date(Date.now() + 8 * 60 * 60 * 1000)
  return new Date(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate())
}

function formatDate(date: Date) {
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${date.getFullYear()}-${month}-${day}`
}

function describe([start, end]: Date[]) {
  const from = formatDate(start)
  const to = formatDate(end)
  return from === to ? from : `${from} 至 ${to}`
}

function openCalendar() {
  keywordInput.value?.blur()
  today.value = beijingToday()
  // 每次打开都恢复已确认的范围，丢弃上一次关闭弹层时未确认的选择。
  pending.value = range.value ?? []
  calendar.value?.reset()
  calendar.value?.scrollToDate(range.value?.[0] ?? today.value)
  showCalendar.value = true
}

function selectRecent(days: number) {
  const start = new Date(today.value)
  start.setDate(start.getDate() - days + 1)
  pending.value = [start, today.value]
  calendar.value?.reset(pending.value)
}

function confirm(dates: Date[]) {
  range.value = dates
  showCalendar.value = false
}

function search() {
  keywordInput.value?.blur()
  keyword.value = keyword.value.trim()
  const [startDate = '', endDate = ''] = range.value?.map(formatDate) ?? []
  emit('apply', { keyword: keyword.value, startDate, endDate })
}

function reset() {
  keyword.value = ''
  range.value = null
  search()
}
</script>

<template>
  <form class="card filters" role="search" aria-label="筛选推广记录" @submit.prevent="search" @reset.prevent="reset">
    <label class="search-field">
      <VanIcon name="search" size="20" aria-hidden="true" />
      <input ref="keywordInput" v-model="keyword" type="search" aria-label="商家名称或编号" placeholder="输入商家名称或编号"
             maxlength="128" enterkeyhint="search" autocomplete="off" />
    </label>
    <div class="date-field" :class="{ selected: range }">
      <button type="button" class="date-trigger" aria-haspopup="dialog" :aria-expanded="showCalendar"
              :aria-label="`选择${eventName}日期范围，${rangeText}`" @click="openCalendar">
        <VanIcon name="calendar-o" size="20" aria-hidden="true" />
        <span class="date-label">{{ eventName }}日期</span>
        <span class="date-value">{{ rangeText }}</span>
        <VanIcon v-if="!range" name="arrow-down" size="14" aria-hidden="true" />
      </button>
      <button v-if="range" type="button" class="date-clear" aria-label="清除日期" @click="range = null">
        <VanIcon name="clear" size="17" aria-hidden="true" />
      </button>
    </div>
    <div class="actions">
      <VanButton native-type="reset">重置</VanButton>
      <VanButton native-type="submit" type="primary">查询</VanButton>
    </div>
    <VanCalendar ref="calendar" v-model:show="showCalendar" class="performance-calendar" teleport="body" :tabindex="0"
                 type="range" position="bottom" switch-mode="year-month" allow-same-day :show-mark="false"
                 :default-date="range" :min-date="minDate" :max-date="today" :aria-label="`${eventName}日期范围`"
                 :confirm-disabled-text="confirmHint" :confirm-text="pending.length === 2 ? '确定 ' + describe(pending) : ''"
                 @select="pending = $event" @confirm="confirm" @keydown.esc="showCalendar = false">
      <template #title>
        <div class="calendar-title">
          <span>{{ eventName }}日期 <small>北京时间，含起止日</small></span>
          <button type="button" @click="selectRecent(1)">今日</button>
          <button type="button" @click="selectRecent(7)">近7天</button>
        </div>
      </template>
    </VanCalendar>
  </form>
</template>

<style scoped>
.filters { display: grid; gap: 9px; margin: 6px 0 12px; padding: 12px; }
.search-field, .date-field {
  display: flex;
  min-width: 0;
  border: 1px solid var(--line);
  border-radius: 11px;
  background: #f6f9ff;
}
.search-field:focus-within, .date-field:focus-within { border-color: var(--blue); }
.search-field, .date-trigger { align-items: center; gap: 8px; padding-inline: 11px; color: var(--blue); }
input {
  display: block;
  min-width: 0;
  min-height: 42px;
  width: 100%;
  padding: 0;
  border: none;
  outline: none;
  margin: 0;
  background: transparent;
  color: var(--ink);
  font: inherit;
  font-size: 16px;
}
input::placeholder { color: #697f9e; font-size: 14px; }
.date-trigger { flex: 1; min-width: 0; min-height: 42px; border-radius: inherit; font-size: 14px; }
.date-label { color: var(--ink); white-space: nowrap; }
.date-value { margin-left: auto; color: var(--muted); font-variant-numeric: tabular-nums; }
.selected .date-trigger { padding-right: 0; }
.selected .date-value { color: var(--blue); }
.date-clear { flex: none; width: 42px; color: var(--muted); }
.actions { display: grid; grid-template-columns: 1fr 2fr; gap: 9px; }
.actions .van-button { height: 42px; border-radius: 11px; font-size: 15px; }
.calendar-title { display: flex; align-items: center; height: 100%; padding: 0 48px 0 13px; gap: 5px; line-height: 1.3; }
.calendar-title span { margin-right: auto; text-align: left; font-size: 15px; }
.calendar-title small { display: block; color: var(--muted); font-size: 11px; font-weight: 400; }
.calendar-title button { min-width: 44px; min-height: 36px; padding-inline: 8px; color: var(--blue); font-size: 13px; }
:global(.performance-calendar) {
  right: 0;
  max-width: 540px;
  margin-inline: auto;
  --van-calendar-popup-height: min(94vh, calc(510px + env(safe-area-inset-bottom)));
  --van-calendar-header-action-width: 42px;
  --van-calendar-day-height: 52px;
  --van-calendar-day-margin-bottom: 2px;
  --van-calendar-confirm-button-height: 42px;
}
:global(.performance-calendar .van-calendar__bottom-info) { bottom: 2px; }
@supports (height: 100dvh) {
  :global(.performance-calendar) { --van-calendar-popup-height: min(94dvh, calc(510px + env(safe-area-inset-bottom))); }
}
@media (max-width: 390px) {
  .selected .date-value { font-size: 13px; }
}
@media (max-width: 374px) {
  .filters { padding: 10px; }
  .selected .date-label { display: none; }
  .selected .date-value { margin: 0 auto; }
}
@media (max-height: 490px) {
  .filters { gap: 6px; margin: 4px 0 8px; padding-block: 7px; }
  input, .date-trigger { min-height: 38px; }
  .actions .van-button { height: 38px; }
  :global(.performance-calendar) {
    --van-calendar-header-title-height: 40px;
    --van-calendar-day-height: 46px;
    --van-calendar-day-font-size: 14px;
    --van-calendar-confirm-button-height: 38px;
  }
}
</style>
