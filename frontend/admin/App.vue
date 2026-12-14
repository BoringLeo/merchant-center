<script setup lang="ts">
import { defineAsyncComponent, ref, onMounted } from 'vue'
import { errorMessage, loginError, request, session } from './api'
import type { Session } from './models'

const Workspace = defineAsyncComponent(() => import('./Workspace.vue'))
const username = ref('')
const password = ref('')
const loading = ref(true)

onMounted(async () => {
  try {
    session.value = await request<Session>('session')
  } catch (reason) {
    loginError.value = errorMessage(reason)
  } finally {
    loading.value = false
  }
})

async function signIn() {
  if (loading.value) return
  loginError.value = ''
  loading.value = true
  try {
    const body = { username: username.value.trim(), password: password.value }
    session.value = await request<Session>('login', { method: 'POST', body })
    username.value = ''
    password.value = ''
  } catch (reason) {
    loginError.value = errorMessage(reason)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <Workspace v-if="session?.authenticated" :user="session" />
  <main v-else id="login" class="login-screen">
    <section class="login-sheet">
      <strong class="wordmark"><span class="mark" aria-hidden="true"></span>商家赋能中心</strong>
      <h1>运营后台登录</h1>
      <form id="loginForm" @submit.prevent="signIn()">
        <label>账号
          <el-input v-model="username" name="username" autocomplete="username" required />
        </label>
        <label>密码
          <el-input v-model="password" name="password" type="password" autocomplete="current-password" required show-password />
        </label>
        <el-button type="primary" native-type="submit" :loading="loading">登录</el-button>
      </form>
      <p v-if="loginError" id="loginError" class="error" role="alert">{{ loginError }}</p>
    </section>
  </main>
</template>
