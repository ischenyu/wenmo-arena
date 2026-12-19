import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { useRoomStore } from '@/stores/room'
import { useSocketStore } from '@/lib/socket'
import { useAppStore } from '@/stores/app'
import { useUIStore } from '@/stores/ui'
import type {
  Announcement,
  LeaderboardEntry,
  MetaStats,
  Question,
  RoomConfig,
  Subject,
  Work,
} from '@/types'
import { sfx } from '@/lib/sfx'

export function useHome() {
  const router = useRouter()
  const auth = useAuthStore()
  const room = useRoomStore()
  const socket = useSocketStore()
  const app = useAppStore()
  const announcements = ref<Announcement[]>([])
  const ui = useUIStore()

  const meta = ref<MetaStats>({ works: 0, questions: 0, players: 0, matches: 0, online: 0 })
  const works = ref<Work[]>([])
  const leaderboard = ref<LeaderboardEntry[]>([])
  const qtypes = ref<string[]>([])
  const subjects = ref<Subject[]>([])
  const loading = ref(true)
  const createOpen = ref(false)
  const creating = ref(false)
  const quickLoading = ref(false)
  const joinCode = ref('')
  const pending = ref(false)
  const sampleQuestion = ref<Question | null>(null)
  let pendingTimer: number | undefined

  const config = reactive<RoomConfig>({
    maxPlayers: 4,
    rounds: 8,
    secondsPerQuestion: 20,
    mode: 'standard',
    durationMinutes: 3,
    subject: 'chinese',
    maxLevel: 0,
    workIds: [],
    qtypes: [],
    difficulty: [],
  })

  const waitingRooms = computed(() => room.rooms.filter((r) => r.status === 'waiting'))
  const playingRooms = computed(() => room.rooms.filter((r) => r.status === 'playing'))
  const readyRooms = computed(() => waitingRooms.value.filter((r) => r.playerCount < r.maxPlayers))
  const myRank = computed(() => leaderboard.value.findIndex((e) => e.userId === auth.user?.id) + 1)

  function navigateIfRoomCreated() {
    watch(
      () => room.room?.code,
      (code) => {
        if (code && pending.value) {
          pending.value = false
          creating.value = false
          quickLoading.value = false
          if (pendingTimer) clearTimeout(pendingTimer)
          createOpen.value = false
          void router.push({ name: 'room', params: { code } })
        }
      },
      { immediate: true },
    )
  }

  function armPending() {
    pending.value = true
    if (pendingTimer) clearTimeout(pendingTimer)
    pendingTimer = window.setTimeout(() => {
      pending.value = false
      creating.value = false
      quickLoading.value = false
      ui.error('进入房间超时，请检查网络连接')
    }, 12000)
  }

  function quickMatch() {
    sfx.click()
    if (!app.realtimeEnabled) {
      ui.warning('当前部署未启用在线房间，可以先玩练习或面对面 PK')
      return
    }
    if (!socket.isOpen) {
      ui.error('实时连接尚未就绪，请稍候')
      return
    }
    quickLoading.value = true
    armPending()
    if (!room.quickMatch()) {
      quickLoading.value = false
      pending.value = false
    }
  }

  function joinRoom(code = joinCode.value) {
    if (!app.realtimeEnabled) {
      ui.warning('当前部署未启用在线房间，可以先玩练习或面对面 PK')
      return
    }
    const clean = code.toUpperCase().trim()
    if (clean.length < 4) {
      ui.warning('请输入完整的房间号')
      return
    }
    sfx.click()
    armPending()
    room.joinRoom(clean)
  }

  function joinRoomCard(code: string) {
    joinCode.value = code
    joinRoom(code)
  }

  function openCreate() {
    if (!app.realtimeEnabled) {
      ui.warning('当前部署未启用在线房间，可以先玩练习或面对面 PK')
      return
    }
    createOpen.value = true
    creating.value = false
  }

  function createRoom() {
    if (!app.realtimeEnabled) return
    sfx.start()
    creating.value = true
    armPending()
    if (!room.createRoom(config)) {
      creating.value = false
      pending.value = false
    }
  }

  function openWork(work: Work) {
    void router.push({ name: 'library', query: { work: work.id } })
  }

  function refreshRooms() {
    room.requestRoomList()
    sfx.click()
  }

  onMounted(async () => {
    navigateIfRoomCreated()
    await app.load()
    if (app.realtimeEnabled) room.requestRoomList()
    api
      .announcements()
      .then((data) => (announcements.value = data.items))
      .catch(() => undefined)
    try {
      const [metaData, workData, board, types, subjectData] = await Promise.all([
        api.meta(),
        api.allWorks(),
        api.leaderboard(6),
        api.questionTypes(),
        api.subjects(),
      ])
      meta.value = metaData
      works.value = workData.items
      leaderboard.value = board.items
      qtypes.value = types.items
      subjects.value = subjectData.items
      const featured = workData.items.find((w) => w.questionCount > 0) || workData.items[0]
      if (featured) {
        const detail = await api.publicQuestions(featured.id, 1, 1)
        sampleQuestion.value = detail.items[0] || null
      }
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '大厅数据加载失败')
    } finally {
      loading.value = false
    }
  })

  watch(
    () => room.online,
    (online) => {
      if (online) meta.value.online = online
    },
  )

  return {
    router,
    auth,
    room,
    socket,
    app,
    announcements,
    ui,
    meta,
    works,
    leaderboard,
    qtypes,
    subjects,
    loading,
    createOpen,
    creating,
    quickLoading,
    joinCode,
    pending,
    sampleQuestion,
    config,
    waitingRooms,
    playingRooms,
    readyRooms,
    myRank,
    navigateIfRoomCreated,
    armPending,
    quickMatch,
    joinRoom,
    joinRoomCard,
    openCreate,
    createRoom,
    openWork,
    refreshRooms,
  }
}
