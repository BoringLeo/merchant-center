<script setup lang="ts">
import { passwordLengthHint, passwordMaxLength, passwordMinLength, passwordSymbols, type PasswordIssues } from '../administrators'

defineProps<{ title: string; issues: PasswordIssues; busy: boolean; pair?: boolean }>()
const password = defineModel<string>('password', { required: true })
const confirmation = defineModel<string>('confirmation', { required: true })
</script>

<template>
  <div :class="{ 'form-pair': pair }">
    <label for="account-password">
      <span>{{ title }} <b aria-hidden="true">*</b></span>
      <el-input id="account-password" v-model="password" :disabled="busy" required type="password" :placeholder="passwordLengthHint"
                :minlength="passwordMinLength" :maxlength="passwordMaxLength" autocomplete="new-password" show-password
                aria-describedby="password-rules" :aria-invalid="Boolean(issues.password)" />
      <small v-if="issues.password" class="danger" role="alert">{{ issues.password }}</small>
    </label>
    <label for="account-confirmation">
      <span>确认密码 <b aria-hidden="true">*</b></span>
      <el-input id="account-confirmation" v-model="confirmation" :disabled="busy" required type="password" placeholder="请再次输入密码"
                :minlength="passwordMinLength" :maxlength="passwordMaxLength" autocomplete="new-password" show-password :aria-invalid="Boolean(issues.confirmation)" />
      <small v-if="issues.confirmation" class="danger" role="alert">{{ issues.confirmation }}</small>
    </label>
  </div>
  <small id="password-rules" class="danger">
    {{ passwordLengthHint }}，大写字母、小写字母、数字、特殊字符中至少包含三类。<br>
    特殊字符仅限 <code>{{ passwordSymbols }}</code>
  </small>
</template>

<style scoped>
b, .danger { color: #ab2323 }
#password-rules { display: block; margin: -6px 0 12px; line-height: 1.65 }
code { white-space: nowrap; font-size: 13px }
</style>
