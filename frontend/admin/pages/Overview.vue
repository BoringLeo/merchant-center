<script setup lang="ts">
import { computed, shallowRef } from 'vue'
import { num } from '../format'
import type { Conversion, Dashboard } from '../models'
import ChannelDialog from '../components/ChannelDialog.vue'
import ConversionTable from '../components/ConversionTable.vue'

const props = defineProps<{ canInspect: boolean; canConvert: boolean; data: Dashboard; hours: string; recent: Conversion[]; recentError: string }>()
const emit = defineEmits<{ conversions: [type?: Conversion['type']]; event: [name: string]; dialog: [open: boolean] }>()
const detail = shallowRef<{ key: 'claims' | 'channels'; until: string; count: number }>()

function canOpen(key: keyof Dashboard['business']) {
  return key === 'claims' || key === 'channels' || props.canConvert
}
function open(key: keyof Dashboard['business']) {
  if (!canOpen(key)) return
  if (key === 'friends' || key === 'joined') {
    emit('conversions', key === 'friends' ? 'friend' : 'joined')
    return
  }
  detail.value = { key, until: props.data.asOf, count: props.data.business[key] }
  emit('dialog', true)
}

function close() {
  detail.value = undefined
  emit('dialog', false)
}

const metrics = {
  claims: '有效领码次数', channels: '新增渠道数', friends: '有效好友人数', joined: '在群人数',
}
const actions = {
  visit: '访问首页', login: '完成登录', industry_select: '选择行业', pitch_copy: '复制话术', claim: '领码成功请求',
}
const peak = computed(() => Math.max(1, ...Object.values(props.data.activity)))
</script>

<template>
  <section class="panel kpis">
    <div class="panelhead">
      <h2>推广成果</h2>
      <button v-if="canConvert" id="drill" class="link" @click="$emit('conversions')">查看获客明细 →</button>
    </div>
    <p class="status-note">好友和在群人数按本次添加或入群时间筛选，只计当前有效的商家，两项分别去重。</p>
    <div class="metricgrid">
      <button v-for="(label, key) in metrics" :key="key" :data-metric="key"
              :disabled="!canOpen(key)" :title="canOpen(key) ? '查看' + label + '明细' : ''" @click="open(key)">
        <small>{{ label }} <span v-if="canOpen(key)" aria-hidden="true">→</span></small>
        <strong class="value">{{ num(data.business[key]) }}</strong>
      </button>
    </div>
  </section>
  <section class="panel">
    <div class="panelhead"><h2>地推员操作</h2><small>含重复查看和重试</small></div>
    <div class="actiongrid">
      <button v-for="(label, key) in actions" :key="key" class="action-count"
              :data-event="key" :disabled="!canInspect" :title="canInspect ? '查看' + label + '日志' : ''" @click="$emit('event', key)">
        <small>{{ label }}</small>
        <strong>{{ num(data.activity[key]) }}</strong>
        <span class="meter"><i :style="{ width: (data.activity[key] || 0) * 100 / peak + '%' }" /></span>
      </button>
    </div>
  </section>
  <section v-if="canConvert" class="panel">
    <div class="panelhead">
      <h2>最近有效记录</h2>
      <button class="link" @click="$emit('conversions')">全部记录 →</button>
    </div>
    <p v-if="recentError" class="error" role="alert">{{ recentError }}</p>
    <ConversionTable v-else :items="recent" compact />
  </section>
  <ChannelDialog v-if="detail" :metric="detail.key" :label="metrics[detail.key]" :count="detail.count"
                 :hours="hours" :until="detail.until" @close="close" />
</template>
