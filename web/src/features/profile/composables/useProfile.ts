import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import { useSocketStore } from '@/lib/socket'
import { sfx, sfxEnabled } from '@/lib/sfx'
import { musicEnabled, musicPlaying, toggleMusic } from '@/lib/music'
import { assetURL } from '@/config/server'
import type { MatchHistory } from '@/types'

export function useProfile() {
  const auth = useAuthStore()
  const ui = useUIStore()
  const socket = useSocketStore()
  const router = useRouter()

  const history = ref<MatchHistory[]>([])
  const loadingHistory = ref(true)
  const editOpen = ref(false)
  const saving = ref(false)
  const form = reactive({ nickname: auth.user?.nickname || '' })
  const emailForm = reactive({ email: auth.user?.email || '', password: '', code: '' })
  const bindingEmail = ref(false)
  const emailVerifying = ref(false)
  const emailResending = ref(false)
  const emailSent = ref(false)
  const uploadingAvatar = ref(false)
  const uploadingBackground = ref(false)

  const backgroundUrl = computed(() => (auth.user?.background ? assetURL(auth.user.background) : ''))

  const winRate = computed(() => {
    const played = auth.user?.gamesPlayed || 0
    return played ? Math.round(((auth.user?.wins || 0) / played) * 100) : 0
  })

  const totalCorrect = computed(() => history.value.reduce((sum, h) => sum + h.correctCount, 0))
  const bestScore = computed(() => history.value.reduce((max, h) => Math.max(max, h.score), 0))
  const bestRank = computed(() => {
    if (!history.value.length) return 0
    return Math.min(...history.value.map((h) => h.rank))
  })

  const achievements = computed(() => [
    {
      key: 'first',
      mark: '初',
      label: '第一次答题',
      desc: '完成首场对局',
      unlocked: (auth.user?.gamesPlayed || 0) >= 1,
    },
    {
      key: 'ten',
      mark: '十',
      label: '十局达人',
      desc: '累计完成 10 局',
      unlocked: (auth.user?.gamesPlayed || 0) >= 10,
    },
    {
      key: 'win',
      mark: '魁',
      label: '拿个第一',
      desc: '获得一次第一名',
      unlocked: (auth.user?.wins || 0) >= 1,
    },
    {
      key: 'rate',
      mark: '胜',
      label: '常胜将军',
      desc: '胜率达到 60%',
      unlocked: winRate.value >= 60 && (auth.user?.gamesPlayed || 0) >= 5,
    },
  ])

  function openEdit() {
    form.nickname = auth.user?.nickname || ''
    editOpen.value = true
  }

  async function saveProfile() {
    if (form.nickname.trim().length < 2) {
      ui.warning('昵称至少 2 个字符')
      return
    }
    saving.value = true
    try {
      await auth.updateProfile(form.nickname.trim())
      editOpen.value = false
      ui.success('昵称已更新')
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '保存失败')
    } finally {
      saving.value = false
    }
  }

  async function bindEmail() {
    if (!emailForm.email.trim() || !emailForm.password) {
      ui.warning('请填写邮箱和当前密码')
      return
    }
    bindingEmail.value = true
    try {
      await api.bindEmail({ email: emailForm.email.trim(), password: emailForm.password })
      await auth.refresh()
      emailForm.password = ''
      emailForm.code = ''
      emailSent.value = true
      ui.success('验证码已发送到邮箱，请查收并完成验证')
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '邮箱绑定失败')
    } finally {
      bindingEmail.value = false
    }
  }

  async function verifyEmailCode() {
    if (emailForm.code.trim().length !== 6) {
      ui.warning('请输入 6 位验证码')
      return
    }
    emailVerifying.value = true
    try {
      await api.verifyEmail({
        email: auth.user?.email || emailForm.email.trim(),
        code: emailForm.code.trim(),
      })
      await auth.refresh()
      emailSent.value = false
      ui.success('邮箱验证成功')
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '验证码验证失败')
    } finally {
      emailVerifying.value = false
    }
  }

  async function resendEmailCode() {
    emailResending.value = true
    try {
      await api.resendEmailVerification()
      emailSent.value = true
      ui.success('新的验证码已发送')
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '验证码发送失败')
    } finally {
      emailResending.value = false
    }
  }

  async function onAvatarFile(event: Event) {
    const input = event.target as HTMLInputElement
    const file = input.files?.[0]
    if (!file) return
    uploadingAvatar.value = true
    try {
      await api.uploadAvatar(file)
      await auth.refresh()
      ui.success('头像已更新')
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '头像上传失败')
    } finally {
      uploadingAvatar.value = false
      input.value = ''
    }
  }

  async function onBackgroundFile(event: Event) {
    const input = event.target as HTMLInputElement
    const file = input.files?.[0]
    if (!file) return
    uploadingBackground.value = true
    try {
      await api.uploadBackground(file)
      await auth.refresh()
      ui.success('主页背景已更新')
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '背景上传失败')
    } finally {
      uploadingBackground.value = false
      input.value = ''
    }
  }

  async function removeBackground() {
    uploadingBackground.value = true
    try {
      await api.deleteBackground()
      await auth.refresh()
      ui.success('主页背景已移除')
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '背景移除失败')
    } finally {
      uploadingBackground.value = false
    }
  }

  async function logout() {
    await auth.logout()
    await router.push('/login')
  }

  onMounted(async () => {
    try {
      await auth.refresh()
      const data = await api.history()
      history.value = data.items
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '战绩加载失败')
    } finally {
      loadingHistory.value = false
    }
  })

  return {
    auth,
    ui,
    socket,
    router,
    history,
    loadingHistory,
    editOpen,
    saving,
    form,
    emailForm,
    bindingEmail,
    emailVerifying,
    emailResending,
    emailSent,
    uploadingAvatar,
    uploadingBackground,
    backgroundUrl,
    winRate,
    totalCorrect,
    bestScore,
    bestRank,
    achievements,
    openEdit,
    saveProfile,
    bindEmail,
    verifyEmailCode,
    resendEmailCode,
    onAvatarFile,
    onBackgroundFile,
    removeBackground,
    logout,
    sfx,
    sfxEnabled,
    musicEnabled,
    musicPlaying,
    toggleMusic,
  }
}
