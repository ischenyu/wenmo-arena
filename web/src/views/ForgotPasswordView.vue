<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api } from '@/lib/api'
import { useUIStore } from '@/stores/ui'

const route = useRoute()
const router = useRouter()
const ui = useUIStore()
const token = computed(() => (typeof route.query.token === 'string' ? route.query.token : ''))
const resetMode = computed(() => Boolean(token.value))
const loading = ref(false)
const done = ref(false)
const form = reactive({ email: '', password: '', confirm: '' })

async function submitEmail() {
  if (!form.email.trim()) {
    ui.warning('请输入绑定邮箱')
    return
  }
  loading.value = true
  try {
    const data = await api.forgotPassword(form.email.trim())
    ui.success(data.message || '如果邮箱已绑定，重置链接会发送到邮箱')
    done.value = true
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '提交失败')
  } finally {
    loading.value = false
  }
}

async function submitReset() {
  if (form.password.length < 8) {
    ui.warning('新密码至少 8 个字符')
    return
  }
  if (form.password !== form.confirm) {
    ui.warning('两次输入的密码不一致')
    return
  }
  loading.value = true
  try {
    await api.resetPassword(token.value, form.password)
    ui.success('密码已重置，请重新登录')
    await router.push('/login')
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '重置失败')
  } finally {
    loading.value = false
  }
}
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

<style scoped>
.forgot-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 2rem 1rem;
}

.forgot-card {
  width: min(430px, 100%);
  padding: 2rem;
}

.forgot-brand {
  display: inline-block;
  margin-bottom: 1.4rem;
  color: var(--muted);
  font-size: 0.64rem;
}

.forgot-card h1 {
  margin: 0.5rem 0;
  font-size: 1.8rem;
}

.forgot-card > p {
  margin: 0 0 1.2rem;
  color: var(--muted);
  font-size: 0.72rem;
  line-height: 1.65;
}

.forgot-form {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.forgot-form label {
  margin-top: 0.35rem;
  color: var(--text-soft);
  font-size: 0.66rem;
}

.forgot-form input {
  padding: 0.7rem;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: #fbfdfb;
  font-size: 0.75rem;
}

.forgot-form .btn {
  margin-top: 0.7rem;
}

.forgot-form small {
  color: var(--muted);
  font-size: 0.58rem;
  line-height: 1.5;
}
</style>
