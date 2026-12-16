<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Button as VanButton, Loading as VanLoading, Popup as VanPopup, showToast } from 'vant'
import PortalIcon from './PortalIcon.vue'
import { contactImage, contactStaffId, secureImage } from './contactCode'
import type { Channel, Industry, Portal, Promoter } from './api'
import { messageOf, PortalError } from './api'
import { claimKeyFor, expireClaimKey } from './claimKey'

const props = defineProps<{ api: Portal; user: Promoter; active: boolean }>()
const emit = defineEmits<{ (event: 'logout'): void; (event: 'results'): void }>()

const industryOrder = ['FOOD', 'RETAIL', 'LIFE', 'FASHION', 'HOME', 'EDU']
const avatarFailed = ref(false)
const avatarUrl = computed(() => {
  const url = props.user.avatarUrl
  return !avatarFailed.value && url && secureImage(url) ? url : ''
})
const initial = computed(() => Array.from(props.user.displayName || props.user.id)[0])
const industries = ref<Industry[]>([])
const loading = ref(true)
const errorText = ref('')
const selected = ref<Industry>()
const pitch = ref<HTMLElement>()
const channel = ref<Channel>()
const claiming = ref(false)
const popupOpen = ref(false)
const imageFailed = ref(false)
const loggingOut = ref(false)

const imageUrl = ref('')
const imageLoaded = ref(false)
const imageAttempt = ref(0)

function notify(message: string) {
  if (!props.api.signal.aborted) showToast({ message, position: 'bottom', duration: 3000 })
}

async function loadIndustries() {
  loading.value = true
  errorText.value = ''
  try {
    const items = await props.api.industries()
    const rank = (item: Industry) => {
      const index = industryOrder.indexOf(item.code)
      return index === -1 ? industryOrder.length : index
    }
    industries.value = items.sort((a, b) => rank(a) - rank(b))
    const current = items.find(item => item.code === selected.value?.code) || items[0]
    selected.value = current
  } catch (error) {
    errorText.value = messageOf(error)
  } finally {
    loading.value = false
  }
}

async function selectIndustry(item: Industry) {
  if (claiming.value || loggingOut.value) return
  selected.value = item
  try {
    await props.api.record(item.code, 'select')
  } catch (error) {
    notify(messageOf(error))
  }
}

async function copyText(text: string, element: HTMLElement): Promise<boolean> {
  if (navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(text)
      return true
    } catch {
      // 部分微信 WebView 仅支持手动选取文本。
    }
  }
  const selection = window.getSelection()
  if (!selection) return false
  const range = document.createRange()
  range.selectNodeContents(element)
  selection.removeAllRanges()
  selection.addRange(range)
  if (!document.execCommand?.('copy')) return false
  selection.removeAllRanges()
  return true
}

async function copyPitch() {
  const item = selected.value
  if (!item?.pitch || !pitch.value) return
  const copied = await copyText(item.pitch, pitch.value).catch(() => false)
  if (!copied) {
    notify('请长按话术复制。')
    return
  }
  notify('话术已复制。')
  try {
    await props.api.record(item.code, 'copy')
  } catch (error) {
    notify(messageOf(error))
  }
}

async function claimCurrent(item: Industry) {
  const user = props.user.id
  const claim = () => props.api.claim(item.code, claimKeyFor(user, item.code, item.version), item.version)
  try {
    return await claim()
  } catch (error) {
    // 名单同步可能改变可用成员。只在服务端确认旧凭据已失效时换新重试一次。
    if (!(error instanceof PortalError) || error.code !== 'CLAIM_EXPIRED' || props.api.signal.aborted) throw error
    expireClaimKey(user, item.code, item.version)
    return claim()
  }
}

async function getCode() {
  const item = selected.value
  if (!item || claiming.value || loggingOut.value) return
  claiming.value = true
  popupOpen.value = false
  try {
    const result = await claimCurrent(item)
    imageUrl.value = contactImage(result, item.code)
    // 重新领到同一张码时也重建图片，避免弹窗快速重开跳过 load 事件。
    imageAttempt.value++
    imageLoaded.value = false
    imageFailed.value = false
    channel.value = result
    popupOpen.value = true
  } catch (error) {
    if (error instanceof PortalError && (error.status === 404 || error.code === 'PROMOTION_CHANGED')) {
      industries.value = []
      channel.value = undefined
      await loadIndustries()
      if (!industries.value.length) selected.value = undefined
    } else if (error instanceof PortalError && error.code === 'CLAIM_EXPIRED') {
      expireClaimKey(props.user.id, item.code, item.version)
    }
    notify(messageOf(error))
  } finally {
    claiming.value = false
  }
}

function releaseImage() {
  if (popupOpen.value) return
  imageUrl.value = ''
  channel.value = undefined
  imageLoaded.value = false
}

async function logout() {
  if (claiming.value || loggingOut.value) return
  loggingOut.value = true
  try {
    await props.api.logout()
    emit('logout')
  } catch (error) {
    notify(messageOf(error))
  } finally {
    loggingOut.value = false
  }
}

onMounted(loadIndustries)
</script>

<template>
  <section id="work" aria-labelledby="work-heading">
    <header class="toolbar">
      <div id="identity">
        <img v-if="avatarUrl" class="avatar" :src="avatarUrl" referrerpolicy="no-referrer" alt="" @error="avatarFailed = true" />
        <span v-else class="avatar" aria-hidden="true">{{ initial }}</span>
        <span>{{ user.displayName || user.id }}</span>
      </div>
      <nav id="dock" aria-label="账户管理">
        <button id="nav-results" class="glass-button" :disabled="claiming || loggingOut" @click="emit('results')">
          <PortalIcon name="chart" />推广明细
        </button>
        <button id="logout" class="glass-button" aria-label="退出登录" :disabled="claiming || loggingOut" @click="logout">
          <PortalIcon name="logout" />
        </button>
      </nav>
    </header>
    <div class="hero">
      <h1 id="work-heading">商家推广助手</h1>
      <p>选择行业，获取推广码</p>
      <img src="./storefront.svg" alt="" />
    </div>
    <section class="card chooser" aria-labelledby="industry-heading">
      <h2 id="industry-heading"><PortalIcon name="grid" />选择行业</h2>
      <VanLoading v-if="loading" class="status" color="var(--blue)" size="20px">正在读取行业…</VanLoading>
      <p v-else-if="errorText" class="status" role="alert">
        {{ errorText }} <button class="link" @click="loadIndustries">重试</button>
      </p>
      <p v-else-if="!industries.length" class="status">暂无可推广的行业，请联系运营。</p>
      <div v-else id="industries" class="industry-list">
        <button
          v-for="item in industries"
          :key="item.code"
          class="industry"
          :data-code="item.code"
          :aria-pressed="item.code === selected?.code"
          :disabled="claiming || loggingOut"
          @click="selectIndustry(item)"
        >
          <PortalIcon :name="item.code" />{{ item.name }}
          <PortalIcon v-if="item.code === selected?.code" name="check" class="selected-mark" />
        </button>
      </div>
    </section>
    <section v-if="selected" id="pitch-card" class="card">
      <div class="section-head">
        <h2><PortalIcon name="pitch" />推广话术</h2>
        <button id="copy" :disabled="!selected.pitch || loggingOut" @click="copyPitch">
          <PortalIcon name="copy" />复制话术
        </button>
      </div>
      <p id="pitch" ref="pitch" class="pitch">{{ selected.pitch || '该行业暂未配置推广话术。' }}</p>
      <div class="action-bar">
        <VanButton
          id="claim"
          block
          type="primary"
          :loading="claiming"
          :disabled="loggingOut"
          loading-text="正在取码…"
          @click="getCode()"
        ><PortalIcon name="qr" />获取推广码</VanButton>
      </div>
    </section>
    <VanPopup
      v-if="active && selected && channel"
      id="code-dialog"
      v-model:show="popupOpen"
      class="channel-popup"
      teleport="body"
      destroy-on-close
      overlay-class="channel-overlay"
      aria-label="推广码"
      @closed="releaseImage"
      @keydown.esc="popupOpen = false"
    >
      <div class="code-card">
        <button id="close-code" type="button" aria-label="关闭" @click="popupOpen = false">
          <PortalIcon name="close" />
        </button>
        <div id="code-asset" class="code-asset">
          <p v-if="imageFailed" role="alert">
            二维码加载失败
            <button class="link" @click="getCode()">重新加载</button>
          </p>
          <template v-else>
            <VanLoading v-if="!imageLoaded" color="var(--blue)" size="22px">正在加载…</VanLoading>
            <img
              v-show="imageLoaded"
              :key="imageAttempt"
              :src="imageUrl"
              :alt="selected.name + '推广码'"
              referrerpolicy="no-referrer"
              @load="imageLoaded = true"
              @error="imageFailed = true"
            />
          </template>
        </div>
        <div class="code-caption">
          <template v-if="imageLoaded && !imageFailed">
            <p id="code-industry">{{ selected.name }}</p>
            <p v-if="(channel.staffCount ?? 1) > 1" id="code-staff">扫码添加企微客服</p>
            <p v-else id="code-staff">企微号：<bdi>{{ contactStaffId(channel) }}</bdi></p>
          </template>
        </div>
      </div>
    </VanPopup>
  </section>
</template>
