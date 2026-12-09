<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppHeader from '@/components/AppHeader.vue'
import FreshBackground from '@/components/FreshBackground.vue'
import EmailReminder from '@/components/EmailReminder.vue'
import GuestNotice from '@/components/GuestNotice.vue'
import MusicPlayer from '@/components/MusicPlayer.vue'
import ToastStack from '@/components/ToastStack.vue'
import { useAuthStore } from '@/stores/auth'
import { useAppStore } from '@/stores/app'
import { useRoomStore } from '@/stores/room'
import { useSocketStore } from '@/lib/socket'
import { useVoiceStore } from '@/stores/voice'
import { useUIStore } from '@/stores/ui'
import { bindMusic } from '@/lib/music'

const auth = useAuthStore()
const app = useAppStore()
const room = useRoomStore()
const socket = useSocketStore()
const voice = useVoiceStore()
const ui = useUIStore()
const route = useRoute()
const router = useRouter()

const showHeader = computed(() => !route.meta.hideHeader)
const showConnectionBanner = computed(
  () => auth.isLoggedIn && app.realtimeEnabled && !socket.isOpen && route.name !== 'login',
)
const showRejoin = computed(() => auth.isLoggedIn && room.room && route.name !== 'room')
const duplicateHint = ref(false)

function closeDuplicateWindow() {
  window.close()
  window.setTimeout(() => {
    if (!window.closed) duplicateHint.value = true
  }, 200)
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
  await auth.init()
  room.init()
  voice.init()
  if (auth.isLoggedIn && app.realtimeEnabled) {
    socket.connect().catch(() => undefined)
  }
  syncMusic()
})

onBeforeUnmount(() => {
  window.removeEventListener('wenmo:auth-expired', handleAuthExpired)
})
</script>

<template>
  <FreshBackground />
  <AppHeader v-if="showHeader" />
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
  <ToastStack />
</template>

<style scoped>
main {
  min-height: 100vh;
  position: relative;
  z-index: 2;
}

.duplicate-mask {
  position: fixed;
  inset: 0;
  z-index: 300;
  display: grid;
  place-items: center;
  padding: 1rem;
  background: rgba(24, 45, 35, 0.35);
  backdrop-filter: blur(6px);
}

.duplicate-card {
  width: min(430px, 100%);
  padding: 1.6rem;
  text-align: center;
}

.duplicate-mark {
  width: 48px;
  height: 48px;
  display: inline-grid;
  place-items: center;
  border-radius: 14px;
  background: #fff2d9;
  color: #b07c24;
  font-weight: 800;
}

.duplicate-card h2 {
  margin: 0.7rem 0 0.4rem;
  font-size: 1.2rem;
}

.duplicate-card p {
  margin: 0;
  color: var(--muted);
  font-size: 0.7rem;
  line-height: 1.7;
}

.duplicate-hint {
  margin-top: 0.6rem !important;
  color: #a3782b !important;
}

.duplicate-actions {
  margin-top: 1rem;
}

.rejoin-banner {
  position: fixed;
  z-index: 700;
  right: 20px;
  bottom: 20px;
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.55rem 0.8rem;
  border-radius: 12px;
  border: 1px solid var(--border-strong);
  background: rgba(12, 18, 29, 0.92);
  color: var(--text-soft);
  font-size: 0.68rem;
  box-shadow: var(--shadow-md);
  backdrop-filter: blur(16px);
  transition:
    border-color 0.2s ease,
    transform 0.2s ease;
}

.rejoin-banner:hover {
  border-color: var(--gold);
  transform: translateY(-2px);
}

.rejoin-banner b {
  color: var(--gold-bright);
  font-family: var(--font-display);
  letter-spacing: 0.12em;
}

.rejoin-banner i {
  margin-left: 0.25rem;
  color: var(--gold);
  font-style: normal;
}

.rejoin-mark {
  width: 24px;
  height: 24px;
  display: grid;
  place-items: center;
  border-radius: 6px;
  background: rgba(18, 163, 124, 0.1);
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.62rem;
}

.connection-banner {
  position: fixed;
  z-index: 800;
  top: calc(var(--header-h) + 12px);
  left: 50%;
  transform: translateX(-50%);
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.45rem 1rem;
  border-radius: 999px;
  border: 1px solid var(--border);
  background: rgba(10, 15, 25, 0.88);
  color: var(--gold);
  font-size: 0.68rem;
  letter-spacing: 0.08em;
  backdrop-filter: blur(14px);
  box-shadow: var(--shadow-md);
  white-space: nowrap;
}

@media (max-width: 800px) {
  .duplicate-mask {
    position: fixed;
    inset: 0;
    z-index: 300;
    display: grid;
    place-items: center;
    padding: 1rem;
    background: rgba(24, 45, 35, 0.35);
    backdrop-filter: blur(6px);
  }

  .duplicate-card {
    width: min(430px, 100%);
    padding: 1.6rem;
    text-align: center;
  }

  .duplicate-mark {
    width: 48px;
    height: 48px;
    display: inline-grid;
    place-items: center;
    border-radius: 14px;
    background: #fff2d9;
    color: #b07c24;
    font-weight: 800;
  }

  .duplicate-card h2 {
    margin: 0.7rem 0 0.4rem;
    font-size: 1.2rem;
  }

  .duplicate-card p {
    margin: 0;
    color: var(--muted);
    font-size: 0.7rem;
    line-height: 1.7;
  }

  .duplicate-hint {
    margin-top: 0.6rem !important;
    color: #a3782b !important;
  }

  .duplicate-actions {
    margin-top: 1rem;
  }

  .rejoin-banner {
    left: 10px;
    right: auto;
    bottom: 62px;
  }
}
</style>
