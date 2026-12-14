<script setup lang="ts">
defineOptions({ inheritAttrs: false })
defineProps<{ label: string; name: string; required?: boolean; error?: string }>()
const value = defineModel<string>({ required: true })
</script>

<template>
  <label :for="'industry-' + name">
    <span>{{ label }}<span v-if="required" class="required" aria-hidden="true"> *</span></span>
    <el-input v-model="value" v-bind="$attrs" :id="'industry-' + name" :name="name" :required="required"
              :aria-invalid="Boolean(error)" :aria-describedby="error ? 'issue-' + name : undefined" />
    <small v-if="error" :id="'issue-' + name" class="field-error" role="alert">{{ error }}</small>
    <slot />
  </label>
</template>

<style scoped>
.required, .field-error { color: #bf3030 }
.required { font-weight: 700 }
</style>
