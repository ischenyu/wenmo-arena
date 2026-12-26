<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import SealLogo from '@/components/user/SealLogo.vue'
import { api } from '@/api'

const route = useRoute()
const error = ref('')
const loginHref = ref(api.oauthStartURL('/'))

const errorMessages: Record<string, string> = {
  state: 'OAuth 登录请求已失效，请重新发起。',
  denied: '已取消 OAuth 授权。',
  not_linked: '该通行证账号尚未关联游戏账号。',
  disabled: '该账号已被停用，无法通过通行证登录。',
  unavailable: '通行证登录暂不可用，请稍后再试。',
  exchange: '通行证登录失败，请稍后再试。',
}

onMounted(() => {
  const oauthError = typeof route.query.oauth_error === 'string' ? route.query.oauth_error : ''
  if (oauthError) {
    error.value = errorMessages[oauthError] || '通行证登录失败，请稍后再试。'
    return
  }
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
  const href = api.oauthStartURL(redirect)
  loginHref.value = href
  window.location.replace(href)
})

function retry() {
  window.location.replace(loginHref.value)
}
</script>

<template>
  <div class="login-page">
    <div class="login-top">
      <RouterLink to="/" class="brand-link"><SealLogo :size="42" /></RouterLink>
      <span class="top-note">和朋友一起，把语文玩明白</span>
    </div>

    <div class="login-stage">
      <section class="hero-side">
        <p class="hero-eyebrow">在线语文答题</p>
        <h1>语文<span>大比拼</span></h1>
        <p class="hero-sub">
          诗词、文言、默写、文化常识，<br />
          和朋友在线 PK，看看谁才是答题王。
        </p>
        <div class="hero-chapters">
          <span>诗词</span><span>文言</span><span>默写</span><span>常识</span><span>阅读理解</span>
        </div>
      </section>

      <section class="form-side">
        <div class="auth-card panel">
          <div class="card-head">
            <span class="eyebrow">天空岛通行证</span>
            <h2>{{ error ? '登录暂不可用' : '正在前往登录…' }}</h2>
            <p v-if="!error">正在跳转 Casdoor，请稍候。</p>
            <p v-else>通行证登录没有完成。</p>
          </div>

          <p v-if="error" class="form-error" role="alert">{{ error }}</p>
          <div v-if="error" class="redirect-actions">
            <button type="button" class="btn btn-lg submit-btn" @click="retry">
              重新跳转 Casdoor
            </button>
            <RouterLink to="/" class="btn btn-sm btn-ghost">返回大厅</RouterLink>
          </div>
          <p v-else class="redirect-note">
            <a :href="loginHref" class="redirect-link">如果未自动跳转，请点此继续</a>
          </p>
        </div>

        <p class="form-footnote">登录和注册均由天空岛通行证统一处理</p>
      </section>
    </div>
  </div>
</template>

<style scoped src="../../styles/views/LoginView.css"></style>
