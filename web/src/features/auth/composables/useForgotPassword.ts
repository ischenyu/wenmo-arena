import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api } from '@/api'
import { useUIStore } from '@/stores/ui'

export function useForgotPassword() {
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

  return {
    route,
    router,
    ui,
    token,
    resetMode,
    loading,
    done,
    form,
    submitEmail,
    submitReset,
  }
}
