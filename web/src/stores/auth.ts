import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { api, getAPIToken, setAPIToken } from '@/api'
import { useSocketStore } from '@/lib/socket'
import type { User } from '@/types'

const USER_KEY = 'wenmo.user'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<User | null>(readCachedUser())
  const loading = ref(false)
  const initialized = ref(false)
  const token = ref(getAPIToken())

  const isLoggedIn = computed(() => Boolean(token.value && user.value))
  const isGuest = computed(() => Boolean(user.value?.isGuest))
  const isMember = computed(() => isLoggedIn.value && !isGuest.value)
  const isAdmin = computed(() => user.value?.role === 'admin' && !isGuest.value)

  async function init() {
    if (initialized.value) return
    initialized.value = true
    if (!token.value) {
      user.value = null
      await createGuest()
      return
    }
    if (!user.value) loading.value = true
    try {
      const data = await api.me()
      user.value = data.user
      if (data.user.isGuest) {
        localStorage.removeItem(USER_KEY)
      } else {
        cacheUser(data.user)
      }
    } catch {
      clearSession()
      await createGuest()
    } finally {
      loading.value = false
    }
  }

  async function createGuest(nickname?: string) {
    loading.value = true
    try {
      const data = await api.guest(nickname ? { nickname } : {})
      applyGuestSession(data.token, data.user)
      return data.user
    } catch {
      token.value = ''
      user.value = null
      initialized.value = true
      return null
    } finally {
      loading.value = false
    }
  }

  async function login(username: string, password: string) {
    loading.value = true
    try {
      const data = await api.login({ username, password })
      applySession(data.token, data.user)
      return data.user
    } finally {
      loading.value = false
    }
  }

  async function register(username: string, password: string, nickname: string) {
    loading.value = true
    try {
      const data = await api.register({ username, password, nickname })
      applySession(data.token, data.user)
      return data.user
    } finally {
      loading.value = false
    }
  }

  async function completeOAuth(code: string) {
    loading.value = true
    try {
      const data = await api.oauthExchange(code)
      applySession(data.token, data.user)
      return { user: data.user, redirect: data.redirect }
    } finally {
      loading.value = false
    }
  }

  function applySession(nextToken: string, nextUser: User) {
    token.value = nextToken
    user.value = nextUser
    setAPIToken(nextToken, true)
    cacheUser(nextUser)
    sessionStorage.removeItem('wenmo.email.reminder')
    initialized.value = true
    // 访客切换到正式账号后必须用新身份重新连接。
    const socket = useSocketStore()
    socket.disconnect()
    window.setTimeout(() => void socket.connect().catch(() => undefined), 0)
  }

  function applyGuestSession(nextToken: string, nextUser: User) {
    token.value = nextToken
    user.value = nextUser
    setAPIToken(nextToken, false)
    localStorage.removeItem(USER_KEY)
    initialized.value = true
  }

  async function updateProfile(nickname: string) {
    const data = await api.updateProfile({ nickname })
    user.value = data.user
    if (data.user.isGuest) localStorage.removeItem(USER_KEY)
    else cacheUser(data.user)
    return data.user
  }

  async function refresh() {
    if (!token.value) return
    const data = await api.me()
    user.value = data.user
    if (!data.user.isGuest) cacheUser(data.user)
  }

  async function logout() {
    try {
      await api.logout?.()
    } catch {
      /* token 无状态，本地清理即可 */
    }
    clearSession()
    const socket = useSocketStore()
    socket.disconnect()
    await createGuest()
    if (token.value) window.setTimeout(() => void socket.connect().catch(() => undefined), 0)
  }

  async function expireToGuest() {
    clearSession()
    const socket = useSocketStore()
    socket.disconnect()
    await createGuest()
    if (token.value) window.setTimeout(() => void socket.connect().catch(() => undefined), 0)
  }

  function clearSession() {
    token.value = ''
    user.value = null
    setAPIToken(null)
    localStorage.removeItem(USER_KEY)
  }

  function cacheUser(nextUser: User) {
    localStorage.setItem(USER_KEY, JSON.stringify(nextUser))
  }

  return {
    user,
    token,
    loading,
    initialized,
    isLoggedIn,
    isGuest,
    isMember,
    isAdmin,
    init,
    createGuest,
    login,
    register,
    completeOAuth,
    logout,
    expireToGuest,
    updateProfile,
    refresh,
    clearSession,
  }
})

function readCachedUser(): User | null {
  try {
    const data = localStorage.getItem(USER_KEY)
    return data ? (JSON.parse(data) as User) : null
  } catch {
    return null
  }
}
