import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { api, getAPIToken, setAPIToken } from '@/lib/api'
import { useSocketStore } from '@/lib/socket'
import type { User } from '@/types'

const USER_KEY = 'wenmo.user'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<User | null>(readCachedUser())
  const loading = ref(false)
  const initialized = ref(false)
  const token = ref(getAPIToken())

  const isLoggedIn = computed(() => Boolean(token.value && user.value))
  const isAdmin = computed(() => user.value?.role === 'admin')

  async function init() {
    if (initialized.value) return
    initialized.value = true
    if (!token.value) {
      user.value = null
      return
    }
    if (!user.value) loading.value = true
    try {
      const data = await api.me()
      user.value = data.user
      cacheUser(data.user)
    } catch {
      clearSession()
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

  function applySession(nextToken: string, nextUser: User) {
    token.value = nextToken
    user.value = nextUser
    setAPIToken(nextToken)
    cacheUser(nextUser)
    initialized.value = true
  }

  async function updateProfile(nickname: string, avatar: string) {
    const data = await api.updateProfile({ nickname, avatar })
    user.value = data.user
    cacheUser(data.user)
    return data.user
  }

  async function refresh() {
    if (!token.value) return
    const data = await api.me()
    user.value = data.user
    cacheUser(data.user)
  }

  async function logout() {
    try {
      await api.logout?.()
    } catch {
      /* token 无状态，本地清理即可 */
    }
    clearSession()
    useSocketStore().disconnect()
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
    isAdmin,
    init,
    login,
    register,
    logout,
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
