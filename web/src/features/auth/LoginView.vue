<script setup lang="ts">
import SealLogo from '@/components/user/SealLogo.vue'
import { useLogin } from './composables/useLogin'

const {
  auth,
  mode,
  showPassword,
  error,
  meta,
  oauthEnabled,
  oauthProviderName,
  form,
  switchMode,
  submit,
  startOAuth,
} = useLogin()
</script>

<template>
  <div class="login-page">
    <div class="login-top">
      <RouterLink to="/login" class="brand-link"><SealLogo :size="42" /></RouterLink>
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

        <div class="quiz-stack" aria-hidden="true">
          <div class="quiz-bubble bubble-a">
            <span class="b-mark">?</span>
            <div>
              <b>第 3 题</b>
              <small>“春风又绿江南岸”的“绿”是什么用法？</small>
            </div>
            <em>+120</em>
          </div>
          <div class="quiz-bubble bubble-b">
            <span class="b-mark">✓</span>
            <div>
              <b>连对 ×3</b>
              <small>状态火热，继续冲！</small>
            </div>
          </div>
          <div class="quiz-bubble bubble-c">
            <span class="b-mark">3</span>
            <div>
              <b>语音已开</b>
              <small>P2P 直连中</small>
            </div>
          </div>
        </div>

        <div class="hero-stats">
          <div>
            <b>{{ meta.questions }}</b
            ><small>道题</small>
          </div>
          <i />
          <div>
            <b>{{ meta.works }}</b
            ><small>篇课文</small>
          </div>
          <i />
          <div>
            <b>{{ meta.online || '—' }}</b
            ><small>人在线</small>
          </div>
        </div>
        <div class="hero-chapters">
          <span>诗词</span><span>文言</span><span>默写</span><span>常识</span><span>阅读理解</span>
        </div>
      </section>

      <section class="form-side">
        <div class="auth-card panel">
          <div class="card-head">
            <span class="eyebrow">欢迎</span>
            <h2>{{ mode === 'login' ? '登录' : '注册账号' }}</h2>
            <p>
              {{
                mode === 'login'
                  ? '输入账号密码，继续你的答题之旅。'
                  : '创建一个账号，和朋友一起玩。'
              }}
            </p>
          </div>

          <div class="mode-tabs">
            <button
              type="button"
              :class="{ active: mode === 'login' }"
              @click="switchMode('login')"
            >
              登录
            </button>
            <button
              type="button"
              :class="{ active: mode === 'register' }"
              @click="switchMode('register')"
            >
              注册
            </button>
            <span class="tab-indicator" :class="{ right: mode === 'register' }" />
          </div>

          <form class="auth-form" @submit.prevent="submit">
            <div class="field">
              <label for="username">用户名</label>
              <div class="input-wrap">
                <span class="input-mark">@</span>
                <input
                  id="username"
                  v-model="form.username"
                  autocomplete="username"
                  placeholder="3-24 位字母、数字或下划线"
                  maxlength="24"
                />
              </div>
            </div>

            <Transition name="slide-up">
              <div v-if="mode === 'register'" class="field">
                <label for="nickname">昵称</label>
                <div class="input-wrap">
                  <span class="input-mark">名</span>
                  <input
                    id="nickname"
                    v-model="form.nickname"
                    placeholder="房间里显示的名字"
                    maxlength="24"
                  />
                </div>
              </div>
            </Transition>

            <div class="field">
              <label for="password">密码</label>
              <div class="input-wrap">
                <span class="input-mark">*</span>
                <input
                  id="password"
                  v-model="form.password"
                  :type="showPassword ? 'text' : 'password'"
                  :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
                  placeholder="至少 8 个字符"
                  maxlength="72"
                />
                <button type="button" class="peek" @click="showPassword = !showPassword">
                  {{ showPassword ? '隐藏' : '显示' }}
                </button>
              </div>
            </div>

            <Transition name="slide-up">
              <div v-if="mode === 'register'" class="field">
                <label for="confirm">确认密码</label>
                <div class="input-wrap">
                  <span class="input-mark">*</span>
                  <input
                    id="confirm"
                    v-model="form.confirm"
                    :type="showPassword ? 'text' : 'password'"
                    autocomplete="new-password"
                    placeholder="再输入一次密码"
                    maxlength="72"
                  />
                </div>
              </div>
            </Transition>

            <Transition name="fade">
              <p v-if="error" class="form-error" role="alert">{{ error }}</p>
            </Transition>

            <button type="submit" class="btn btn-lg submit-btn" :disabled="auth.loading">
              <span v-if="auth.loading" class="spinner" />
              {{ auth.loading ? '请稍候…' : mode === 'login' ? '登录' : '注册' }}
            </button>
          </form>

          <template v-if="oauthEnabled">
            <div class="oauth-divider"><span>或</span></div>
            <button type="button" class="btn btn-lg oauth-btn" @click="startOAuth">
              <span class="oauth-mark">O</span>
              <span>{{ oauthProviderName }}登录</span>
            </button>
            <p class="oauth-note">
              过渡期同时支持游戏密码和 {{ oauthProviderName }}两种登录方式，不会自动创建新账号。
            </p>
          </template>

          <p v-if="mode === 'login'" class="forgot-link">
            <RouterLink to="/forgot-password">忘记密码？</RouterLink>
          </p>

          <p class="switch-hint">
            {{ mode === 'login' ? '还没有账号？' : '已经有账号？' }}
            <button type="button" @click="switchMode(mode === 'login' ? 'register' : 'login')">
              {{ mode === 'login' ? '立即注册' : '去登录' }}
            </button>
          </p>

          <RouterLink to="/" class="guest-enter"> 先以访客身份玩 <span>→</span> </RouterLink>
          <p class="guest-enter-note">访客可以正常组队和练习，但战绩不会保存。</p>
        </div>

        <p class="form-footnote">文明答题 · 友好交流 · 语音直连失败会自动切换服务器中继</p>
      </section>
    </div>
  </div>
</template>

<style scoped src="../../styles/views/LoginView.css"></style>
