<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppHeader from '@/components/layout/AppHeader.vue'
import FreshBackground from '@/components/layout/FreshBackground.vue'
import EmailReminder from '@/components/notices/EmailReminder.vue'
import GuestNotice from '@/components/notices/GuestNotice.vue'
import MusicPlayer from '@/components/media/MusicPlayer.vue'
import ToastStack from '@/components/common/ToastStack.vue'
import ReleaseNotesModal from '@/components/common/ReleaseNotesModal.vue'
import { useAuthStore } from '@/stores/auth'
import { useAppStore } from '@/stores/app'
import { useRoomStore } from '@/stores/room'
import { useSocketStore } from '@/lib/socket'
import { useVoiceStore } from '@/stores/voice'
import { useUIStore } from '@/stores/ui'
import { bindMusic } from '@/lib/music'
import { api } from '@/api'

const auth = useAuthStore()
const app = useAppStore()
const room = useRoomStore()
const socket = useSocketStore()
const voice = useVoiceStore()
const ui = useUIStore()
const route = useRoute()
const router = useRouter()

const showHeader = computed(() => !route.meta.hideHeader)
// 面对面 PK 自己已有静态背景；关闭全局动态模糊背景，避免高分屏核显重复合成。
const showFreshBackground = computed(() => route.name !== 'face')
const updateAvailable = ref(false)
const BUILD_ID_KEY = 'wenmo.build.id'
let buildPollTimer: number | undefined
let reloadTimer: number | undefined
let reloading = false
const showConnectionBanner = computed(
  () =>
    auth.isLoggedIn &&
    app.realtimeEnabled &&
    !socket.isOpen &&
    route.name !== 'login' &&
    route.name !== 'oauth-callback',
)
const showRejoin = computed(() => auth.isLoggedIn && room.room && route.name !== 'room')
const duplicateHint = ref(false)
const releaseOpen = ref(false)
const releaseNotes = computed(() => app.config?.releases || [])
const currentBuild = computed(
  () => app.config?.gitCommitShort || app.config?.buildVersion || app.config?.version || 'dev',
)

function maybeShowReleaseNotes() {
  if (!app.config?.gitCommitShort || !releaseNotes.value.length) return
  try {
    const seen = localStorage.getItem('wenmo.release.seen')
    if (seen === app.config.gitCommitShort) return
    releaseOpen.value = true
  } catch {
    /* 隐私模式禁用 localStorage 时不弹更新 */
  }
}

function closeReleaseNotes() {
  releaseOpen.value = false
  try {
    if (app.config?.gitCommitShort) localStorage.setItem('wenmo.release.seen', app.config.gitCommitShort)
  } catch {
    /* ignore */
  }
}

function closeDuplicateWindow() {
  window.close()
  window.setTimeout(() => {
    if (!window.closed) duplicateHint.value = true
  }, 200)
}

// 静态资源带内容哈希并长期缓存；这里用 index.html 计算出的构建标识
// 判断服务器是否已经换了新前端。旧页面检测到变化后提示并自动刷新。
function applyBuildId(buildId?: string) {
  if (!import.meta.env.PROD || !buildId || reloading) return
  let stored = ''
  try {
    // 用 sessionStorage 按标签页记录，避免一个标签页刷新后
    // 其他旧标签页误以为已经是最新版本。
    stored = sessionStorage.getItem(BUILD_ID_KEY) || ''
    if (!stored) {
      sessionStorage.setItem(BUILD_ID_KEY, buildId)
      return
    }
    if (stored === buildId) return
    // 先写入新标识，避免刷新后再次判定为旧版本造成循环刷新。
    sessionStorage.setItem(BUILD_ID_KEY, buildId)
  } catch {
    return
  }
  updateAvailable.value = true
  reloading = true
  reloadTimer = window.setTimeout(() => window.location.reload(), 1800)
}

async function pollBuildId() {
  try {
    const config = await api.publicConfig()
    applyBuildId(config.buildId)
  } catch {
    /* 网络异常时保持当前页面，不打断答题 */
  }
}

function onVisibilityChange() {
  if (document.visibilityState === 'visible') void pollBuildId()
}

function reloadNow() {
  window.location.reload()
}

async function handleAuthExpired() {
  const wasGuest = auth.isGuest
  await auth.expireToGuest()
  ui.warning(wasGuest ? '访客身份已更新' : '登录状态已失效，已切换到访客模式')
  void router.push({ name: 'home' })
}

function syncMusic() {
  if (route.name === 'room' && room.room?.status === 'playing') bindMusic('game')
  else bindMusic('lobby')
}

watch(
  () => auth.isLoggedIn,
  (loggedIn) => {
    if (loggedIn) {
      room.init()
      voice.init()
      if (app.realtimeEnabled) socket.connect().catch(() => undefined)
    } else {
      socket.disconnect()
    }
  },
)

watch(
  () => [route.name, room.room?.status],
  () => syncMusic(),
)

watch(
  () => room.game?.phase,
  (phase) => {
    if (phase === 'reveal') syncMusic()
  },
)

onMounted(async () => {
  window.addEventListener('wenmo:auth-expired', handleAuthExpired)
  await app.load()
  applyBuildId(app.config?.buildId)
  maybeShowReleaseNotes()
  await auth.init()
  room.init()
  voice.init()
  if (auth.isLoggedIn && app.realtimeEnabled) {
    socket.connect().catch(() => undefined)
  }
  syncMusic()
  document.addEventListener('visibilitychange', onVisibilityChange)
  buildPollTimer = window.setInterval(() => void pollBuildId(), 5 * 60 * 1000)
})

onBeforeUnmount(() => {
  window.removeEventListener('wenmo:auth-expired', handleAuthExpired)
  document.removeEventListener('visibilitychange', onVisibilityChange)
  if (buildPollTimer) window.clearInterval(buildPollTimer)
  if (reloadTimer) window.clearTimeout(reloadTimer)
})
</script>

<template>
  <FreshBackground v-if="showFreshBackground" />
  <AppHeader v-if="showHeader" />
  <div
    v-if="!showHeader"
    class="latency-float"
    :class="{ 'latency-below': route.name === 'face' }"
    :title="socket.isOpen ? '与服务器的实时延迟' : '正在连接服务器'"
  >
    <i :class="{ on: socket.isOpen }" />
    {{ socket.isOpen ? `${socket.latency} ms` : '-- ms' }}
  </div>
  <Transition name="fade">
    <div v-if="showConnectionBanner" class="connection-banner">
      <span class="spinner" />
      {{ socket.status === 'reconnecting' ? '正在重新连接…' : '正在连接服务器…' }}
    </div>
  </Transition>

  <Transition name="slide-up">
    <button
      v-if="showRejoin"
      type="button"
      class="rejoin-banner"
      @click="router.push({ name: 'room', params: { code: room.room?.code } })"
    >
      <span class="rejoin-mark">房</span>
      <span
        >你还在房间 <b>{{ room.room?.code }}</b> 里</span
      >
      <i>返回 →</i>
    </button>
  </Transition>

  <main>
    <RouterView v-slot="{ Component, route: current }">
      <Transition name="page" mode="out-in">
        <component :is="Component" :key="current.path" />
      </Transition>
    </RouterView>
  </main>

  <GuestNotice />
  <EmailReminder />
  <Transition name="fade">
    <div v-if="socket.duplicate" class="duplicate-mask">
      <div class="duplicate-card panel">
        <span class="duplicate-mark">窗</span>
        <h2>账号已在其他窗口登录</h2>
        <p>
          为避免两个窗口同时操作，此窗口的实时连接已断开。请关闭重复窗口，只保留最新打开的那一个。
        </p>
        <p v-if="duplicateHint" class="duplicate-hint">
          浏览器不允许自动关闭时，请手动关闭当前标签页。
        </p>
        <div class="duplicate-actions">
          <button type="button" class="btn" @click="closeDuplicateWindow">关闭此窗口</button>
        </div>
      </div>
    </div>
  </Transition>

  <MusicPlayer v-if="!route.meta.hideMusic" />
  <ReleaseNotesModal
    :open="releaseOpen"
    :releases="releaseNotes"
    :current="currentBuild"
    @close="closeReleaseNotes"
  />
  <ToastStack />

  <Transition name="fade">
    <div v-if="updateAvailable" class="update-mask">
      <div class="update-card panel">
        <span class="update-mark">新</span>
        <h2>发现新版本</h2>
        <p>正在刷新并加载最新资源，请稍候…</p>
        <button type="button" class="btn btn-sm" @click="reloadNow">立即刷新</button>
      </div>
    </div>
  </Transition>
</template>

<style scoped src="./styles/app.css"></style>
