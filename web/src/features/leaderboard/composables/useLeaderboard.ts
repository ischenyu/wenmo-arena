import { computed, onMounted, ref } from 'vue'
import { api } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import type { LeaderboardEntry } from '@/types'

export function useLeaderboard() {
  const auth = useAuthStore()
  const ui = useUIStore()
  const entries = ref<LeaderboardEntry[]>([])
  const loading = ref(true)

  const podium = computed(() => ({
    first: entries.value.find((e) => e.rank === 1),
    second: entries.value.find((e) => e.rank === 2),
    third: entries.value.find((e) => e.rank === 3),
    rest: entries.value.filter((e) => e.rank > 3),
  }))

  const myEntry = computed(() => entries.value.find((e) => e.userId === auth.user?.id))
  const totalGames = computed(() => entries.value.reduce((sum, e) => sum + e.gamesPlayed, 0))

  onMounted(async () => {
    try {
      const data = await api.leaderboard(50)
      entries.value = data.items
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '排行榜加载失败')
    } finally {
      loading.value = false
    }
  })

  return {
    auth,
    ui,
    entries,
    loading,
    podium,
    myEntry,
    totalGames,
  }
}
