<script setup lang="ts">
import { useForgotPassword } from './composables/useForgotPassword'

const { resetMode, loading, done, form, submitEmail, submitReset } = useForgotPassword()
</script>

<template>
  <div class="page forgot-page">
    <div class="forgot-card panel">
      <RouterLink to="/login" class="forgot-brand">← 返回登录</RouterLink>
      <span class="eyebrow">{{ resetMode ? '设置新密码' : '找回密码' }}</span>
      <h1>{{ resetMode ? '换一个新密码' : '用邮箱找回密码' }}</h1>
      <p v-if="!resetMode">输入绑定邮箱，我们会发送一个 30 分钟内有效的重置链接。</p>
      <p v-else>链接仅可使用一次。设置新密码后，原密码立即失效。</p>

      <form v-if="!resetMode" class="forgot-form" @submit.prevent="submitEmail">
        <label for="email">邮箱</label>
        <input
          id="email"
          v-model="form.email"
          type="email"
          maxlength="254"
          placeholder="you@example.com"
        />
        <button type="submit" class="btn" :disabled="loading || done">
          {{ loading ? '发送中…' : done ? '已提交' : '发送重置链接' }}
        </button>
        <small v-if="done">如果没有收到，请检查垃圾邮箱或确认账号已绑定邮箱。</small>
      </form>

      <form v-else class="forgot-form" @submit.prevent="submitReset">
        <label for="new-password">新密码</label>
        <input
          id="new-password"
          v-model="form.password"
          type="password"
          maxlength="72"
          autocomplete="new-password"
          placeholder="至少 8 个字符"
        />
        <label for="confirm-password">确认新密码</label>
        <input
          id="confirm-password"
          v-model="form.confirm"
          type="password"
          maxlength="72"
          autocomplete="new-password"
          placeholder="再输入一次"
        />
        <button type="submit" class="btn" :disabled="loading">
          {{ loading ? '提交中…' : '重置密码' }}
        </button>
        <small>建议使用 8 位以上、包含字母和数字的密码。</small>
      </form>
    </div>
  </div>
</template>

<style scoped src="../../styles/views/ForgotPasswordView.css"></style>
