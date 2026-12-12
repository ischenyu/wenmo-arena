<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useSocketStore } from '@/lib/socket'
import { useAppStore } from '@/stores/app'
import { useUIStore } from '@/stores/ui'
import SealLogo from './SealLogo.vue'
import PlayerAvatar from './PlayerAvatar.vue'

const auth = useAuthStore()
const socket = useSocketStore()
const app = useAppStore()
const ui = useUIStore()
const route = useRoute()
const router = useRouter()

const scrolled = ref(false)
const userOpen = ref(false)
const mobileOpen = ref(false)
const headerRef = ref<HTMLElement | null>(null)

const nav = [
  { to: '/', label: '首页' },
  { to: '/library', label: '题库' },
  { to: '/practice', label: '练习' },
  { to: '/face-to-face', label: '面对面' },
  { to: '/leaderboard', label: '排行' },
  { to: '/profile', label: '我的' },
]

function onScroll() {
  scrolled.value = window.scrollY > 12
}

function onDocumentClick(event: MouseEvent) {
  if (!headerRef.value?.contains(event.target as Node)) {
    userOpen.value = false
    mobileOpen.value = false
  }
}

async function logout() {
  userOpen.value = false
  await auth.logout()
  ui.toast('已退出，已切换为访客模式', 'info')
  await router.push('/')
}

onMounted(() => {
  window.addEventListener('scroll', onScroll, { passive: true })
  document.addEventListener('click', onDocumentClick)
  onScroll()
})

onBeforeUnmount(() => {
  window.removeEventListener('scroll', onScroll)
  document.removeEventListener('click', onDocumentClick)
})
</script>

<template>
  <header ref="headerRef" class="app-header" :class="{ scrolled, 'menu-open': mobileOpen }">
    <div class="container header-inner">
      <RouterLink to="/" class="logo-link" @click="mobileOpen = false">
        <SealLogo :size="42" />
      </RouterLink>

      <nav class="desktop-nav">
        <RouterLink
          v-for="item in nav"
          :key="item.to"
          :to="item.to"
          class="nav-link"
          :class="{ active: route.path === item.to }"
        >
          {{ item.label }}
        </RouterLink>
        <RouterLink
          v-if="auth.isAdmin"
          to="/admin"
          class="nav-link"
          :class="{ active: route.path === '/admin' }"
        >
          管理
        </RouterLink>
      </nav>

      <div class="header-right">
        <div
          class="connection"
          :class="[socket.status, { practice: !app.realtimeEnabled }]"
          :title="socket.isOpen ? `延迟 ${socket.latency}ms` : '实时连接中'"
        >
          <i />
          <span>{{
            !app.realtimeEnabled ? '练习模式' : socket.isOpen ? `${socket.latency} ms` : '连接中'
          }}</span>
        </div>

        <div class="user-wrap">
          <RouterLink v-if="auth.isGuest" to="/login" class="btn btn-sm guest-login"
            >登录保存</RouterLink
          >
          <button class="user-btn" type="button" @click.stop="userOpen = !userOpen">
            <PlayerAvatar
              :id="auth.user?.id"
              :nickname="auth.user?.nickname"
              :avatar="auth.user?.avatar"
              :size="38"
              :ring="false"
            />
            <span class="user-name">{{ auth.user?.nickname }}</span>
            <span v-if="auth.isGuest" class="guest-tag">访客</span>
            <svg class="chev" :class="{ open: userOpen }" viewBox="0 0 12 8" width="10" height="7">
              <path
                d="M1 1l5 5 5-5"
                fill="none"
                stroke="currentColor"
                stroke-width="1.4"
                stroke-linecap="round"
              />
            </svg>
          </button>
          <Transition name="pop">
            <div v-if="userOpen" class="user-menu panel">
              <div class="menu-head">
                <PlayerAvatar
                  :id="auth.user?.id"
                  :nickname="auth.user?.nickname"
                  :avatar="auth.user?.avatar"
                  :size="46"
                  :ring="false"
                />
                <div>
                  <strong>{{ auth.user?.nickname }}</strong>
                  <small v-if="auth.isGuest">访客模式 · 不保存战绩</small>
                  <small v-else>@{{ auth.user?.username }}</small>
                </div>
              </div>
              <div v-if="auth.isGuest" class="guest-menu-note">
                可以正常组队、练习和面对面 PK，但战绩不会保存。
              </div>
              <div v-else class="menu-stats">
                <span
                  ><b>{{ auth.user?.totalScore || 0 }}</b> 积分</span
                >
                <span
                  ><b>{{ auth.user?.wins || 0 }}</b> 胜局</span
                >
              </div>
              <RouterLink to="/profile" class="menu-item" @click="userOpen = false">
                <span>个人中心</span><i>→</i>
              </RouterLink>
              <RouterLink
                v-if="auth.isGuest"
                to="/login"
                class="menu-item"
                @click="userOpen = false"
              >
                <span>登录 / 注册（保存战绩）</span><i>→</i>
              </RouterLink>
              <RouterLink
                v-if="auth.isAdmin"
                to="/admin"
                class="menu-item"
                @click="userOpen = false"
              >
                <span>管理后台</span><i>→</i>
              </RouterLink>
              <button v-if="!auth.isGuest" type="button" class="menu-item danger" @click="logout">
                <span>退出登录</span><i>⏻</i>
              </button>
            </div>
          </Transition>
        </div>

        <button class="mobile-toggle icon-btn" type="button" @click.stop="mobileOpen = !mobileOpen">
          <span class="hamburger" :class="{ open: mobileOpen }"><i /><i /><i /></span>
        </button>
      </div>
    </div>

    <Transition name="slide-up">
      <nav v-if="mobileOpen" class="mobile-nav">
        <RouterLink
          v-for="item in nav"
          :key="item.to"
          :to="item.to"
          class="mobile-link"
          @click="mobileOpen = false"
        >
          {{ item.label }}
        </RouterLink>
        <RouterLink v-if="auth.isGuest" to="/login" class="mobile-link" @click="mobileOpen = false">
          登录保存
        </RouterLink>
        <RouterLink v-if="auth.isAdmin" to="/admin" class="mobile-link" @click="mobileOpen = false">
          <span class="nav-mark admin">管</span> 管理
        </RouterLink>
      </nav>
    </Transition>
  </header>
</template>

<style scoped>
.app-header {
  position: fixed;
  z-index: 100;
  inset: 0 0 auto;
  height: var(--header-h);
  transition:
    background 0.3s ease,
    border-color 0.3s ease,
    backdrop-filter 0.3s ease;
  border-bottom: 1px solid transparent;
}

.app-header.scrolled,
.app-header.menu-open {
  background: rgba(7, 11, 19, 0.84);
  border-bottom-color: var(--border);
  backdrop-filter: blur(18px);
}

.header-inner {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1.5rem;
}

.logo-link {
  display: flex;
  color: inherit;
  flex: none;
}

.desktop-nav {
  display: flex;
  align-items: center;
  gap: 0.35rem;
  margin-left: 1rem;
}

.guest-login {
  white-space: nowrap;
}

@media (max-width: 1280px) {
  .guest-login {
    display: none;
  }
}

.guest-tag {
  padding: 0.12rem 0.4rem;
  border-radius: 999px;
  background: #fff4dc;
  color: #a3782b;
  font-size: 0.54rem;
  font-weight: 700;
}

.guest-menu-note {
  margin: 0.5rem 0;
  padding: 0.55rem 0.65rem;
  border-radius: 8px;
  background: #fffaf0;
  color: #8a7148;
  font-size: 0.6rem;
  line-height: 1.6;
}

.nav-link {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.62rem 0.92rem;
  border-radius: 999px;
  color: var(--text-soft);
  font-size: 0.84rem;
  letter-spacing: 0.06em;
  transition:
    color 0.2s ease,
    background 0.2s ease;
}

.nav-link:hover {
  color: var(--paper);
  background: rgba(255, 255, 255, 0.035);
}

.nav-link.active {
  color: var(--gold-bright);
  background: rgba(18, 163, 124, 0.075);
}

.nav-link.active::after {
  content: '';
  position: absolute;
  left: 50%;
  bottom: 3px;
  width: 16px;
  height: 1px;
  transform: translateX(-50%);
  background: var(--gold);
}

.nav-mark {
  display: grid;
  place-items: center;
  width: 21px;
  height: 21px;
  border-radius: 5px;
  border: 1px solid rgba(18, 163, 124, 0.26);
  background: rgba(18, 163, 124, 0.07);
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.65rem;
}

.nav-mark.admin {
  color: #ffb7a8;
  border-color: rgba(210, 90, 67, 0.35);
  background: rgba(210, 90, 67, 0.1);
}

.header-right {
  display: flex;
  align-items: center;
  gap: 0.85rem;
}

.connection {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  color: var(--muted);
  font-size: 0.7rem;
  letter-spacing: 0.08em;
}

.connection i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--gold);
  box-shadow: 0 0 8px var(--gold);
}

.connection.open {
  color: var(--jade);
}

.connection.open i {
  background: var(--jade);
  box-shadow: 0 0 8px rgba(105, 198, 164, 0.8);
}

.connection.connecting i,
.connection.reconnecting i {
  animation: pulse-glow 1.1s ease-in-out infinite;
}

.user-wrap {
  position: relative;
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.user-btn {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.3rem 0.5rem 0.3rem 0.32rem;
  border-radius: 999px;
  border: 1px solid transparent;
  color: var(--text);
  transition: all 0.2s ease;
}

.user-btn:hover {
  background: rgba(255, 255, 255, 0.04);
  border-color: var(--border);
}

.user-name {
  font-size: 0.82rem;
  max-width: 100px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chev {
  color: var(--muted);
  transition: transform 0.2s ease;
}

.chev.open {
  transform: rotate(180deg);
}

.user-menu {
  position: absolute;
  top: calc(100% + 12px);
  right: 0;
  width: 260px;
  padding: 1rem;
  box-shadow: var(--shadow-lg);
  transform-origin: top right;
}

.menu-head {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding-bottom: 0.85rem;
  border-bottom: 1px solid var(--border);
}

.menu-head strong {
  display: block;
  font-size: 0.88rem;
}

.menu-head small {
  color: var(--muted);
  font-size: 0.7rem;
}

.menu-stats {
  display: flex;
  gap: 1.5rem;
  padding: 0.8rem 0.2rem;
  color: var(--muted);
  font-size: 0.7rem;
}

.menu-stats b {
  color: var(--gold-bright);
  font-family: var(--font-display);
  font-size: 1rem;
  margin-right: 0.2rem;
}

.menu-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 0.62rem 0.5rem;
  border-radius: 8px;
  color: var(--text-soft);
  font-size: 0.8rem;
  text-align: left;
  transition: all 0.2s ease;
}

.menu-item i {
  font-style: normal;
  color: var(--muted);
}

.menu-item:hover {
  background: rgba(18, 163, 124, 0.07);
  color: var(--gold-bright);
}

.menu-item.danger:hover {
  background: rgba(226, 107, 91, 0.08);
  color: #ffb3a7;
}

.mobile-toggle {
  display: none;
}

.hamburger {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 16px;
}

.hamburger i {
  height: 1.5px;
  background: var(--text-soft);
  border-radius: 2px;
  transition: all 0.25s ease;
}

.hamburger.open i:nth-child(1) {
  transform: translateY(5.5px) rotate(45deg);
}

.hamburger.open i:nth-child(2) {
  opacity: 0;
}

.hamburger.open i:nth-child(3) {
  transform: translateY(-5.5px) rotate(-45deg);
}

.mobile-nav {
  display: none;
}

@media (max-width: 1120px) {
  .desktop-nav {
    display: none;
  }

  .user-name {
    display: none;
  }

  .mobile-toggle {
    display: inline-flex;
  }

  .mobile-nav {
    display: grid;
    grid-template-columns: repeat(2, 1fr);
    gap: 0.5rem;
    padding: 0.8rem 1rem 1.1rem;
    background: rgba(7, 11, 19, 0.96);
    border-bottom: 1px solid var(--border);
    backdrop-filter: blur(18px);
  }

  .mobile-link {
    display: flex;
    align-items: center;
    gap: 0.55rem;
    padding: 0.85rem;
    border: 1px solid var(--border);
    border-radius: 10px;
    color: var(--text-soft);
    font-size: 0.82rem;
  }
}
</style>
