<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{ modelValue: string[]; title: string; locked: boolean }>()
const emit = defineEmits<{ 'update:modelValue': [parts: string[]] }>()
const parts = computed(() => props.modelValue)
const length = computed(() => parts.value.map(part => part.trim()).join('\n').length)

function update(index: number, value?: string) {
  const next = [...parts.value]
  if (value === undefined) next.splice(index, 1)
  else next[index] = value
  emit('update:modelValue', next)
}

function move(index: number, step: number) {
  const next = [...parts.value]
  const [part] = next.splice(index, 1)
  next.splice(index + step, 0, part)
  emit('update:modelValue', next)
}
</script>

<template>
  <div class="messages">
    <div class="panelhead">
      <b>{{ title }}</b>
      <small :class="{ danger: length > 1000 }">共 {{ parts.length }} 条消息 · {{ length }} / 1000 字符</small>
    </div>
    <div v-for="(_, index) in parts" :key="index" class="segment">
      <div class="row">
        <b>消息 {{ index + 1 }}</b>
        <button class="link tools-end" :disabled="locked || index === 0" :aria-label="'上移消息 ' + (index + 1)" title="上移" @click="move(index,-1)">↑</button>
        <button class="link" :disabled="locked || index === parts.length - 1" :aria-label="'下移消息 ' + (index + 1)" title="下移" @click="move(index,1)">↓</button>
        <button class="link" :disabled="locked || parts.length === 1" :aria-label="'删除消息 ' + (index + 1)" title="删除" @click="update(index)">
          <svg width="16" height="16" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.6">
            <path d="M3 6h18M6 6l1 15h10l1-15M9 6V3h6v3M10 10v7M14 10v7"/>
          </svg>
        </button>
      </div>
      <el-input :model-value="parts[index]" type="textarea" :autosize="{ minRows: 2, maxRows: 7 }" :aria-label="'消息 ' + (index + 1)"
                placeholder="填写加好友后的欢迎消息" :disabled="locked" @update:model-value="update(index, $event)" />
    </div>
    <button class="link add" :disabled="locked || parts.length >= 10" @click="emit('update:modelValue', [...parts, ''])">
      {{ parts.length >= 10 ? '最多 10 条消息' : '＋ 添加一条消息' }}
    </button>
  </div>
</template>

<style scoped>
.panelhead { flex-wrap: wrap; gap: 8px }
.messages b { font-size: 13px; font-weight: 550 }
.segment b { color: var(--blue) }
.segment { background: var(--bg); padding: 10px 14px 14px; border: 1px solid var(--line); border-radius: 9px; margin-bottom: 14px }
.segment .row { margin-bottom: 6px; gap: 4px }
.segment .link { display: grid; place-items: center; color: var(--ink); width: 29px; height: 29px; font-size: 17px; padding: 0 }
.segment .link:hover:not(:disabled) { color: var(--blue); text-decoration: none; background: white; border-radius: 5px }
.segment .link:disabled { opacity: .3 }
.add { width: 100%; border: 1px dashed var(--el-color-primary-light-7); border-radius: 8px; padding: 10px }
.add:hover:not(:disabled) { background: var(--tint); text-decoration: none }
</style>
