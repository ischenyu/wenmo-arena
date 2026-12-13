import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { api } from '@/api'
import { useAuthStore } from '@/stores/auth'

export function useVerifyEmail() {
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

  return {
    route,
    auth,
    state,
    message,
  }
}
