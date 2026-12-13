import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { api } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import type { PublicProfile } from '@/types'

export function usePublicProfile() {
  const route = useRoute()
  const auth = useAuthStore()
  const ui = useUIStore()

  const profile = ref<PublicProfile | null>(null)
  const loading = ref(true)
  const error = ref('')

  const user = computed(() => profile.value?.user)
  const history = computed(() => profile.value?.history || [])
  const isSelf = computed(() => Boolean(user.value && auth.user?.id === user.value.id))
  const winRate = computed(() => {
    const played = user.value?.gamesPlayed || 0
    return played ? Math.round(((user.value?.wins || 0) / played) * 100) : 0
  })
  const totalCorrect = computed(() =>
    history.value.reduce((sum, item) => sum + item.correctCount, 0),
  )
  const bestScore = computed(() =>
    history.value.reduce((max, item) => Math.max(max, item.score), 0),
  )
  const bestRank = computed(() => {
    if (!history.value.length) return 0
    return Math.min(...history.value.map((item) => item.rank))
  })
  const achievements = computed(() => [
    {
      key: 'first',
      mark: '初',
      label: '第一次答题',
      desc: '完成首场对局',
      unlocked: (user.value?.gamesPlayed || 0) >= 1,
    },
    {
      key: 'ten',
      mark: '十',
      label: '十局达人',
      desc: '累计完成 10 局',
      unlocked: (user.value?.gamesPlayed || 0) >= 10,
    },
    {
      key: 'win',
      mark: '魁',
      label: '拿个第一',
      desc: '获得一次第一名',
      unlocked: (user.value?.wins || 0) >= 1,
    },
    {
      key: 'rate',
      mark: '胜',
      label: '常胜将军',
      desc: '胜率达到 60%',
      unlocked: winRate.value >= 60 && (user.value?.gamesPlayed || 0) >= 5,
    },
  ])

  async function load() {
    loading.value = true
    error.value = ''
    const id = Number(route.params.id)
    if (!Number.isInteger(id) || id <= 0) {
      error.value = '用户不存在或已停用'
      loading.value = false
      return
    }
    try {
      profile.value = await api.publicUser(id)
    } catch (err) {
      error.value = err instanceof Error ? err.message : '玩家主页加载失败'
      ui.error(error.value)
    } finally {
      loading.value = false
    }
  }

  onMounted(load)

  return {
    route,
    auth,
    ui,
    profile,
    loading,
    error,
    user,
    history,
    isSelf,
    winRate,
    totalCorrect,
    bestScore,
    bestRank,
    achievements,
    load,
  }
}
