<script setup lang="ts">
import { onMounted, onUnmounted, ref, shallowRef } from 'vue'
import { Button as VanButton, Loading as VanLoading } from 'vant'
import { createPortal, loginApi, messageOf, PortalError } from './api'
import { isLoginConfig, loginEntry } from './login'
import type { LoginConfig, PerformanceType, Portal, Promoter } from './api'
import PortalIcon from './PortalIcon.vue'
import PromotionPanel from './PromotionPanel.vue'
import PerformancePanel from './PerformancePanel.vue'

const config = ref<LoginConfig>()
const session = shallowRef<{ user: Promoter; api: Portal }>()
const busy = ref(true)
const loginMessage = ref('')
type Page = 'work' | 'results' | 'history'
const page = ref<Page>('work')
const category = ref<PerformanceType>('friend')

function endSession(message = '') {
  session.value?.api.cancel()
  session.value = undefined
  loginMessage.value = message
  page.value = 'work'
  category.value = 'friend'
  if (history.state?.portalPage) history.replaceState(null, '', location.pathname + location.search)
}

function enter(user: Promoter) {
  session.value = { user, api: createPortal(endSession) }
  loginMessage.value = ''
  window.scrollTo(0, 0)
}

async function boot() {
  busy.value = true
  config.value = undefined
  try {
    const options = await loginApi.config()
    if (!isLoginConfig(options)) {
      throw new Error('微信登录尚未配置，请联系运营。')
    }
    config.value = options
    enter(await loginApi.me())
    restorePage()
  } catch (error) {
    const signedOut = error instanceof PortalError && error.status === 401
    endSession(config.value?.loginNotice || (signedOut && config.value ? '' : messageOf(error)))
  } finally {
    busy.value = false
  }
  if (config.value) void loginApi.visit().catch(() => {})
}

function signIn() {
  if (!config.value || busy.value) return
  const entry = loginEntry(config.value, location.origin)
  if (entry.kind === 'unavailable') {
    loginMessage.value = '微信授权地址无效，请联系运营。'
    return
  }
  // 由浏览器直接完成授权跳转，避免额外请求生成或消费 OAuth state。
  location.assign(entry.url)
}

function restorePage() {
  if (!session.value) return
  const state = history.state
  page.value = state?.portalPage === 'history' || state?.portalPage === 'results' ? state.portalPage : 'work'
  category.value = state?.category === 'joined' ? 'joined' : 'friend'
  window.scrollTo(0, 0)
}

function navigate(next: 'results' | 'history') {
  if (next === page.value) return
  const hash = next === 'history' ? '#/results/history' : '#/results'
  history.pushState({ portalPage: next, category: category.value }, '', hash)
  page.value = next
  window.scrollTo(0, 0)
}

function selectCategory(type: PerformanceType) {
  category.value = type
  if (history.state?.portalPage === 'results') {
    history.replaceState({ ...history.state, category: type }, '')
  }
}

function goBack() {
  if (history.state?.portalPage === page.value) {
    history.back()
    return
  }
  page.value = page.value === 'history' ? 'results' : 'work'
  window.scrollTo(0, 0)
}

onMounted(() => {
  window.addEventListener('popstate', restorePage)
  void boot()
})
onUnmounted(() => {
  window.removeEventListener('popstate', restorePage)
  session.value?.api.cancel()
})
</script>

<template>
  <main v-if="!session" id="login" class="page login">
    <section class="welcome" aria-labelledby="login-title">
      <div class="login-scene" aria-hidden="true">
        <img src="./storefront.svg" alt="" width="200" height="150" />
      </div>
      <h1 id="login-title">商家赋能中心</h1>
      <p class="services">行业推广<span></span>客服对接<span></span>业绩查询</p>
      <div id="login-actions" class="login-actions">
        <p v-if="loginMessage && !busy" id="login-help" role="alert">{{ loginMessage }}</p>
        <VanLoading v-if="busy" color="var(--blue)" size="21px">正在登录…</VanLoading>
        <VanButton v-else-if="!config" block type="primary" @click="boot">重新连接</VanButton>
        <VanButton v-else block class="wechat-login" type="primary" @click="signIn">
          <PortalIcon name="chat" />微信授权登录
        </VanButton>
      </div>
    </section>
  </main>
  <main v-else class="page" :class="page === 'work' ? 'work' : 'results'">
    <PromotionPanel
      v-show="page === 'work'"
      :api="session.api"
      :user="session.user"
      :active="page === 'work'"
      @logout="endSession()"
      @results="navigate('results')"
    />
    <PerformancePanel
      v-if="page !== 'work'"
      :api="session.api"
      :archive="page === 'history'"
      :type="category"
      @select="selectCategory"
      @more="navigate('history')"
      @back="goBack"
    />
  </main>
</template>
