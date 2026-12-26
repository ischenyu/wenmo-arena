<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import SealLogo from '@/components/user/SealLogo.vue'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const ui = useUIStore()

const state = ref<'working' | 'failed'>('working')
const error = ref('')

function safeTarget(raw: string) {
  if (!raw.startsWith('/') || raw.startsWith('//') || raw.includes('\\')) return '/'
  return raw
}

function fail(message: string) {
  state.value = 'failed'
  error.value = message
}

onMounted(async () => {
  const code = typeof route.query.code === 'string' ? route.query.code : ''
  if (!code) {
    fail('登录回调缺少凭证，请重新发起 OAuth 登录。')
    return
  }
  try {
    const result = await auth.completeOAuth(code)
    ui.success(`欢迎回来，${result.user.nickname}`)
    await router.replace(safeTarget(result.redirect))
  } catch (err) {
    fail(err instanceof Error ? err.message : 'OAuth 登录失败，请稍后再试。')
  }
})
</script>

<template>
  <div class="oauth-callback-page">
    <div class="oauth-callback-card panel">
      <SealLogo :size="54" />
      <span class="eyebrow">OAuth 登录</span>
      <template v-if="state === 'working'">
        <h1>正在完成登录…</h1>
        <p>正在验证授权并连接到你的账号。</p>
        <span class="oauth-spinner spinner" aria-label="登录中" />
      </template>
      <template v-else>
        <h1>登录没有完成</h1>
        <p class="oauth-error" role="alert">{{ error }}</p>
        <RouterLink to="/login" class="btn">返回登录</RouterLink>
      </template>
    </div>
  </div>
</template>

<style scoped>
.oauth-callback-page {
  position: relative;
  z-index: 2;
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 1.5rem;
}

.oauth-callback-card {
  width: min(460px, 100%);
  padding: 2.4rem 2rem;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.55rem;
  text-align: center;
  background:
    radial-gradient(circle at 85% 0, rgba(18, 163, 124, 0.08), transparent 42%),
    linear-gradient(155deg, rgba(24, 35, 54, 0.83), rgba(8, 13, 22, 0.92));
}

.eyebrow {
  color: var(--gold);
  letter-spacing: 0.34em;
  font-size: 0.62rem;
}

h1 {
  margin: 0.2rem 0 0;
  font-family: var(--font-display);
  font-size: 1.65rem;
  letter-spacing: 0.08em;
  color: var(--paper);
}

p {
  margin: 0;
  color: var(--muted);
  font-size: 0.76rem;
  line-height: 1.7;
}

.oauth-error {
  color: #ffb4a7;
  background: rgba(226, 107, 91, 0.08);
  border: 1px solid rgba(226, 107, 91, 0.22);
  border-radius: 8px;
  padding: 0.6rem 0.75rem;
  margin: 0.4rem 0 0.5rem;
}

.oauth-spinner {
  margin-top: 1rem;
  width: 1.15rem;
  height: 1.15rem;
  border-width: 2px;
}
</style>
