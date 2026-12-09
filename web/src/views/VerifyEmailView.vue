<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { api } from '@/lib/api'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const auth = useAuthStore()
const state = ref<'loading' | 'ok' | 'error'>('loading')
const message = ref('')

onMounted(async () => {
  const token = typeof route.query.token === 'string' ? route.query.token : ''
  if (!token) {
    state.value = 'error'
    message.value = '验证链接缺少 token'
    return
  }
  try {
    await api.verifyEmail({ token })
    state.value = 'ok'
    if (auth.isLoggedIn) await auth.refresh()
  } catch (error) {
    state.value = 'error'
    message.value = error instanceof Error ? error.message : '验证链接已失效'
  }
})
</script>

<template>
  <div class="page verify-page">
    <div class="verify-card panel">
      <span class="verify-mark">{{ state === 'ok' ? '✓' : state === 'error' ? '!' : '邮' }}</span>
      <h1>
        {{ state === 'ok' ? '邮箱验证成功' : state === 'error' ? '验证失败' : '正在验证邮箱…' }}
      </h1>
      <p v-if="state === 'loading'">请稍候，正在确认验证链接。</p>
      <p v-else-if="state === 'ok'">邮箱已验证，可以用于找回密码。</p>
      <p v-else>{{ message }}</p>
      <div class="verify-actions">
        <RouterLink v-if="state === 'ok'" :to="auth.isMember ? '/profile' : '/login'" class="btn">
          {{ auth.isMember ? '返回个人中心' : '去登录' }}
        </RouterLink>
        <RouterLink v-else-if="state === 'error'" to="/profile#email" class="btn btn-ghost">
          回到个人中心
        </RouterLink>
      </div>
    </div>
  </div>
</template>

<style scoped>
.verify-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 2rem 1rem;
}

.verify-card {
  width: min(440px, 100%);
  padding: 2rem;
  text-align: center;
}

.verify-mark {
  width: 52px;
  height: 52px;
  display: inline-grid;
  place-items: center;
  border-radius: 14px;
  background: #eaf9f2;
  color: #0f9d79;
  font-size: 1.15rem;
  font-weight: 800;
}

.verify-card h1 {
  margin: 0.8rem 0 0.4rem;
  font-size: 1.7rem;
}

.verify-card p {
  margin: 0;
  color: var(--muted);
  font-size: 0.72rem;
  line-height: 1.7;
}

.verify-actions {
  margin-top: 1.2rem;
}
</style>
