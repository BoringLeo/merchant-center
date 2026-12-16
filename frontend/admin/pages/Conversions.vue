<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import type { ConversionFilters, ConversionPage, Dimensions } from '../models'
import { blankConversions, date, num, timeRanges } from '../format'
import ConversionTable from '../components/ConversionTable.vue'
import Pager from '../components/Pager.vue'

const props = defineProps<{
  data: ConversionPage
  dimensions: Dimensions
  filters: ConversionFilters
  offset: number
  busy: boolean
  canViewPromoters: boolean
}>()
const emit = defineEmits<{ search: [filters: ConversionFilters]; move: [offset: number] }>()
const query = reactive({ ...props.filters })
const message = ref('')
const dirty = computed(() => (Object.keys(query) as (keyof ConversionFilters)[]).some(key => query[key] !== props.filters[key]))
const promoter = computed(() => props.dimensions.promoters.find(item => item.value === props.filters.promoter))
const typeTabs = computed(() => [
  { label: '全部记录', value: '', count: props.data.friends + props.data.joined },
  { label: '加好友', value: 'friend', count: props.data.friends },
  { label: '进群', value: 'joined', count: props.data.joined },
])

function chooseType(type: string) {
  if (props.busy || dirty.value || query.type === type) return
  query.type = type
  submit()
}

function submit() {
  if (props.busy) return
  if (Boolean(query.from) !== Boolean(query.to) || query.from > query.to) {
    message.value = '请同时填写有效的起止日，或清空两个日期。'
    return
  }
  message.value = ''
  emit('search', { ...query })
}

function reset() {
  Object.assign(query, blankConversions())
  submit()
}
</script>

<template>
  <section class="panel">
    <div v-if="filters.promoter" class="panelhead">
      <h2>{{ promoter?.label || filters.promoter }} · 推广明细</h2>
      <a v-if="canViewPromoters" href="#promoters" class="link">返回地推人员账号</a>
    </div>
    <form id="conversionForm" class="toolbar" @submit.prevent="submit">
      <label>时间范围
        <el-select v-model="query.hours" name="hours" :disabled="Boolean(query.from || query.to)">
          <el-option v-for="range in timeRanges" :key="range.value" v-bind="range" />
        </el-select>
      </label>
      <label>起始日<el-input v-model="query.from" name="from" type="date" /></label>
      <label>截止日<el-input v-model="query.to" name="to" type="date" /></label>
      <button v-if="query.from || query.to" type="button" class="link" @click="query.from = ''; query.to = ''">清除日期</button>
      <label>地推员
        <el-select v-model="query.promoter" name="promoter" placeholder="全部" filterable>
          <el-option label="全部" value="" />
          <el-option v-for="item in dimensions.promoters" :key="item.value" :value="item.value"
                     :label="item.label ? item.label + ' · ' + item.value : item.value" />
        </el-select>
      </label>
      <label>行业
        <el-select v-model="query.industry" name="industry" placeholder="全部">
          <el-option label="全部" value="" />
          <el-option v-for="item in dimensions.industries" :key="item.value" v-bind="item" />
        </el-select>
      </label>
      <label>接待客服
        <el-select v-model="query.staff" name="staff" placeholder="全部" filterable>
          <el-option label="全部" value="" />
          <el-option v-for="staff in dimensions.staff" :key="staff" :value="staff" />
        </el-select>
      </label>
      <el-button type="primary" native-type="submit" :disabled="busy">查询</el-button>
      <el-button id="convClear" :disabled="busy" @click="reset">重置</el-button>
    </form>
    <p v-if="message" class="error" role="alert">{{ message }}</p>
    <p v-else-if="dirty" class="pending">筛选条件已更改，点击「查询」更新结果。</p>
    <p v-else class="status-note">按北京时间统计{{ query.from ? '，含起止日' : '' }} · 截至 {{ date(data.asOf) }} · 删除好友或离群后保留首次获客记录，重新添加不重复计数</p>
  </section>
  <section class="panel">
    <div class="type-tabs" aria-label="获客类型">
      <button v-for="tab in typeTabs" :key="tab.value" :aria-pressed="filters.type === tab.value"
              :disabled="busy || dirty" @click="chooseType(tab.value)">
        {{ tab.label }} <b>{{ num(tab.count) }}</b>
      </button>
    </div>
    <ConversionTable :key="JSON.stringify([offset, filters])" :items="data.items" />
    <Pager :offset="offset" :count="data.items.length" :has-more="data.hasMore" :busy="busy || dirty" @move="emit('move', $event)" />
  </section>
</template>
