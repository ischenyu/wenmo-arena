<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import { api } from '@/lib/api'
import type { MetaStats } from '@/types'
import { sfx } from '@/lib/sfx'
import SealLogo from '@/components/SealLogo.vue'

const auth = useAuthStore()
const ui = useUIStore()
const route = useRoute()
const router = useRouter()

const mode = ref<'login' | 'register'>('login')
const showPassword = ref(false)
const error = ref('')
const meta = ref<MetaStats>({ works: 69, questions: 2714, players: 0, matches: 0, online: 0 })

const form = reactive({
  username: '',
  password: '',
  nickname: '',
  confirm: '',
})

const switchMode = (next: 'login' | 'register') => {
  mode.value = next
  error.value = ''
}

async function submit() {
  error.value = ''
  if (!form.username.trim() || !form.password) {
    error.value = '请填写用户名和密码'
    return
  }
  if (mode.value === 'register') {
    if (!/^[a-zA-Z0-9_]{3,24}$/.test(form.username.trim())) {
      error.value = '用户名需为 3-24 位字母、数字或下划线'
      return
    }
    if (form.password.length < 8) {
      error.value = '密码至少需要 8 个字符'
      return
    }
    if (form.password !== form.confirm) {
      error.value = '两次输入的密码不一致'
      return
    }
    if (form.nickname.trim().length < 2) {
      error.value = '昵称至少需要 2 个字'
      return
    }
  }
  try {
    sfx.unlock()
    if (mode.value === 'login') {
      await auth.login(form.username.trim(), form.password)
      ui.success('欢迎回来，开始答题吧')
    } else {
      await auth.register(form.username.trim(), form.password, form.nickname.trim())
      ui.success('注册成功，开始答题吧')
    }
    sfx.start()
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
    await router.push(redirect)
  } catch (err) {
    error.value = err instanceof Error ? err.message : '操作失败，请稍后再试'
  }
}

onMounted(async () => {
  try {
    meta.value = await api.meta()
  } catch {
    /* 登录页不阻塞 */
  }
  if (route.query.expired) error.value = '登录状态已失效，请重新登录'
})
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

<style scoped>
.login-page {
  position: relative;
  z-index: 2;
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  padding: 1.4rem clamp(1.2rem, 4vw, 4rem) 5.5rem;
  overflow: hidden;
}

.login-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.brand-link {
  color: inherit;
}

.top-note {
  color: var(--muted);
  font-family: var(--font-display);
  font-size: 0.7rem;
  letter-spacing: 0.32em;
}

.login-stage {
  flex: 1;
  display: grid;
  grid-template-columns: minmax(0, 1.08fr) minmax(360px, 0.92fr);
  align-items: center;
  gap: clamp(2rem, 6vw, 7rem);
  width: min(1240px, 100%);
  margin: 0 auto;
  padding: 2rem 0;
}

.hero-side {
  position: relative;
  padding-left: clamp(0rem, 3vw, 2.5rem);
  animation: rise-in 0.9s cubic-bezier(0.2, 0.8, 0.3, 1) both;
}

.hero-eyebrow {
  margin: 0 0 1rem;
  color: var(--gold);
  font-size: 0.65rem;
  letter-spacing: 0.4em;
}

h1 {
  margin: 0;
  font-family: var(--font-display);
  font-size: clamp(3.2rem, 7.5vw, 6.4rem);
  font-weight: 600;
  line-height: 1.02;
  letter-spacing: 0.08em;
  color: var(--paper);
  text-shadow: 0 16px 50px rgba(0, 0, 0, 0.4);
}

h1 span {
  position: relative;
  background: linear-gradient(180deg, #7fe6c6, #12a37c 55%, #087f63);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

h1 span::after {
  content: '';
  position: absolute;
  left: 4%;
  right: 0;
  bottom: -10px;
  height: 2px;
  background: linear-gradient(90deg, var(--vermilion), transparent 80%);
  transform-origin: left;
  animation: draw-line 1.1s 0.4s cubic-bezier(0.2, 0.8, 0.3, 1) both;
}

.hero-sub {
  margin: 1.4rem 0 0;
  color: var(--text-soft);
  font-size: clamp(0.82rem, 1.2vw, 0.95rem);
  line-height: 2;
  letter-spacing: 0.08em;
}

.hero-stats {
  display: flex;
  align-items: center;
  gap: 1.4rem;
  margin-top: 2.2rem;
}

.hero-stats div {
  display: flex;
  align-items: baseline;
  gap: 0.45rem;
}

.hero-stats b {
  font-family: var(--font-display);
  font-size: clamp(1.3rem, 2.2vw, 1.8rem);
  font-weight: 500;
  color: var(--gold-bright);
}

.hero-stats small {
  color: var(--muted);
  font-size: 0.64rem;
  letter-spacing: 0.08em;
}

.hero-stats i {
  width: 1px;
  height: 18px;
  background: var(--border);
}

.hero-chapters {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  margin-top: 1.7rem;
}

.hero-chapters span {
  padding: 0.3rem 0.7rem;
  border: 1px solid var(--border);
  border-radius: 999px;
  color: var(--muted);
  font-size: 0.64rem;
  letter-spacing: 0.1em;
}

.vertical-poem {
  position: absolute;
  right: -1rem;
  top: 4%;
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
  font-family: var(--font-display);
  font-size: 0.72rem;
  letter-spacing: 0.2em;
  color: rgba(18, 163, 124, 0.35);
  writing-mode: vertical-rl;
}

.hero-emblem {
  position: absolute;
  right: clamp(-30px, 2vw, 40px);
  bottom: 0;
  width: clamp(150px, 20vw, 250px);
  height: clamp(150px, 20vw, 250px);
  opacity: 0.5;
  pointer-events: none;
}

.emblem-ring {
  position: absolute;
  inset: 12%;
  border: 1px solid rgba(18, 163, 124, 0.18);
  border-radius: 50%;
}

.ring-a {
  animation: spin 40s linear infinite;
  border-style: dashed;
}

.ring-b {
  inset: 25%;
  border-color: rgba(18, 163, 124, 0.1);
  animation: spin 28s linear infinite reverse;
}

.emblem-core {
  position: absolute;
  inset: 36%;
  display: grid;
  place-items: center;
  border-radius: 50%;
  border: 1px solid rgba(18, 163, 124, 0.24);
  background: radial-gradient(circle, rgba(18, 163, 124, 0.1), transparent 70%);
  font-family: var(--font-display);
  font-size: clamp(1.8rem, 4vw, 3rem);
  color: rgba(18, 163, 124, 0.65);
}

.emblem-dot {
  position: absolute;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--gold);
  box-shadow: 0 0 12px var(--gold);
}

.dot-a {
  top: 7%;
  left: 48%;
}

.dot-b {
  right: 5%;
  top: 62%;
}

.dot-c {
  left: 10%;
  bottom: 22%;
}

.form-side {
  animation: rise-in 0.9s 0.12s cubic-bezier(0.2, 0.8, 0.3, 1) both;
}

.auth-card {
  padding: 2rem clamp(1.3rem, 3vw, 2.2rem) 1.5rem;
  background:
    radial-gradient(circle at 85% 0%, rgba(18, 163, 124, 0.08), transparent 38%),
    linear-gradient(155deg, rgba(24, 35, 54, 0.83), rgba(8, 13, 22, 0.92));
}

.card-head h2 {
  margin: 0.4rem 0 0.4rem;
  font-family: var(--font-display);
  font-size: 1.8rem;
  font-weight: 600;
  letter-spacing: 0.1em;
}

.card-head p {
  margin: 0;
  color: var(--muted);
  font-size: 0.75rem;
  line-height: 1.6;
}

.mode-tabs {
  position: relative;
  display: flex;
  margin: 1.5rem 0 1.2rem;
  padding: 4px;
  border: 1px solid var(--border);
  border-radius: 999px;
  background: rgba(4, 8, 14, 0.4);
}

.mode-tabs button {
  position: relative;
  z-index: 1;
  flex: 1;
  padding: 0.5rem;
  color: var(--muted);
  font-size: 0.76rem;
  letter-spacing: 0.16em;
  transition: color 0.25s;
}

.mode-tabs button.active {
  color: #17120a;
  font-weight: 700;
}

.tab-indicator {
  position: absolute;
  top: 4px;
  bottom: 4px;
  left: 4px;
  width: calc(50% - 4px);
  border-radius: 999px;
  background: linear-gradient(135deg, #20bd95, #0b9474);
  transition: transform 0.3s cubic-bezier(0.2, 0.8, 0.3, 1);
}

.tab-indicator.right {
  transform: translateX(100%);
}

.auth-form {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.input-wrap {
  position: relative;
  display: flex;
  align-items: center;
}

.input-mark {
  position: absolute;
  left: 0.85rem;
  z-index: 1;
  color: var(--gold-dim);
  font-family: var(--font-display);
  font-size: 0.7rem;
  pointer-events: none;
}

.input-wrap input {
  padding-left: 2.5rem;
  background: rgba(3, 6, 11, 0.42);
}

.peek {
  position: absolute;
  right: 0.8rem;
  color: var(--muted);
  font-size: 0.65rem;
}

.peek:hover {
  color: var(--gold);
}

.form-error {
  margin: 0;
  padding: 0.55rem 0.7rem;
  border-radius: 8px;
  color: #ffb4a7;
  background: rgba(226, 107, 91, 0.08);
  border: 1px solid rgba(226, 107, 91, 0.22);
  font-size: 0.7rem;
}

.submit-btn {
  width: 100%;
  margin-top: 0.35rem;
  letter-spacing: 0.22em;
}

.guest-enter {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  margin-top: 1.1rem;
  color: #0f9d79;
  font-size: 0.72rem;
  font-weight: 700;
}

.guest-enter span {
  transition: transform 0.2s;
}

.guest-enter:hover span {
  transform: translateX(3px);
}

.guest-enter-note {
  margin: 0.3rem 0 0;
  color: var(--muted);
  font-size: 0.6rem;
}

.forgot-link {
  margin: 0.7rem 0 0;
  text-align: right;
  font-size: 0.64rem;
}

.forgot-link a {
  color: var(--muted);
}

.switch-hint {
  margin: 1.1rem 0 0;
  text-align: center;
  color: var(--muted);
  font-size: 0.7rem;
}

.switch-hint button {
  color: var(--gold);
  font-size: inherit;
}

.switch-hint button:hover {
  color: var(--gold-bright);
}

.form-footnote {
  margin: 1rem 0 0;
  text-align: center;
  color: #809486;
  font-size: 0.6rem;
  letter-spacing: 0.06em;
}

@media (max-width: 900px) {
  .login-stage {
    grid-template-columns: 1fr;
    gap: 2rem;
    padding-top: 1rem;
  }

  .hero-side {
    padding-left: 0;
    text-align: center;
  }

  .vertical-poem,
  .hero-emblem {
    display: none;
  }

  .hero-eyebrow {
    margin-bottom: 0.6rem;
  }

  h1 {
    font-size: clamp(2.8rem, 13vw, 4.2rem);
  }

  .hero-sub {
    margin-top: 0.9rem;
  }

  .hero-stats,
  .hero-chapters {
    justify-content: center;
  }

  .hero-stats {
    margin-top: 1.4rem;
  }

  .hero-chapters {
    display: none;
  }

  .form-side {
    width: min(430px, 100%);
    margin: 0 auto;
  }
}

@media (max-height: 800px) and (min-width: 901px) {
  .hero-emblem {
    opacity: 0.28;
  }

  .login-stage {
    padding: 1rem 0;
  }
}
</style>
