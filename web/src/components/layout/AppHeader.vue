<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useSocketStore } from '@/lib/socket'
import { useAppStore } from '@/stores/app'
import { useUIStore } from '@/stores/ui'
import SealLogo from '../user/SealLogo.vue'
import PlayerAvatar from '../user/PlayerAvatar.vue'

const auth = useAuthStore()
const socket = useSocketStore()
const app = useAppStore()
const ui = useUIStore()
const route = useRoute()
const router = useRouter()

const scrolled = ref(false)
const userOpen = ref(false)
const mobileOpen = ref(false)
const currentBuild = computed(
  () => app.config?.gitCommitShort || app.config?.buildVersion || app.config?.version || 'dev',
)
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
        <span class="build-chip" :title="`当前构建版本 ${app.config?.gitCommit || currentBuild}`">
          v{{ currentBuild }}
        </span>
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

<style scoped src="../../styles/components/AppHeader.css"></style>
