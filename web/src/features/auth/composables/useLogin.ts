import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useAppStore } from '@/stores/app'
import { useUIStore } from '@/stores/ui'
import { api } from '@/api'
import type { MetaStats } from '@/types'
import { sfx } from '@/lib/sfx'

export function useLogin() {
  const auth = useAuthStore()
  const app = useAppStore()
  const ui = useUIStore()
  const route = useRoute()
  const router = useRouter()

  const mode = ref<'login' | 'register'>('login')
  const showPassword = ref(false)
  const error = ref('')
  const meta = ref<MetaStats>({ works: 69, questions: 2714, players: 0, matches: 0, online: 0 })
  const oauthEnabled = computed(() => app.config?.oauthEnabled === true)
  const oauthProviderName = computed(() => app.config?.oauthProviderName || 'OAuth')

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

  function startOAuth() {
    sfx.unlock()
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
    window.location.href = api.oauthStartURL(redirect)
  }

  onMounted(async () => {
    try {
      meta.value = await api.meta()
    } catch {
      /* 登录页不阻塞 */
    }
    if (route.query.expired) error.value = '登录状态已失效，请重新登录'
    if (typeof route.query.oauth_error === 'string') {
      const messages: Record<string, string> = {
        state: 'OAuth 登录请求已失效，请重新发起。',
        denied: '已取消 OAuth 授权。',
        not_linked: '该 OAuth 账号尚未关联本站账号。请先用密码登录并绑定邮箱，或联系管理员。',
        disabled: '该账号已被停用，无法通过 OAuth 登录。',
        unavailable: 'OAuth 登录暂不可用，请稍后再试或使用密码登录。',
        exchange: 'OAuth 登录失败，请稍后再试。',
      }
      error.value = messages[route.query.oauth_error] || 'OAuth 登录失败，请稍后再试。'
    }
  })

  return {
    auth,
    ui,
    route,
    router,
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
  }
}
