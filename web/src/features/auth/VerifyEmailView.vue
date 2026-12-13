<script setup lang="ts">
import { useVerifyEmail } from './composables/useVerifyEmail'

const { auth, state, message } = useVerifyEmail()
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

<style scoped src="../../styles/views/VerifyEmailView.css"></style>
