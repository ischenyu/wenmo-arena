import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useRoomStore } from '@/stores/room'
import { useSocketStore } from '@/lib/socket'
import { useVoiceStore } from '@/stores/voice'
import { useUIStore } from '@/stores/ui'
import { sfx } from '@/lib/sfx'
import type { RoomConfig, Subject, Work } from '@/types'
import { api } from '@/api'

export function useRoom() {
  const route = useRoute()
  const router = useRouter()
  const auth = useAuthStore()
  const roomStore = useRoomStore()
  const socket = useSocketStore()
  const voice = useVoiceStore()
  const ui = useUIStore()

  const code = computed(() => String(route.params.code || '').toUpperCase())
  const room = computed(() => roomStore.room)
  const game = computed(() => roomStore.game)
  const question = computed(() => game.value?.question || null)
  const phase = computed(() => game.value?.phase || 'waiting')
  const isHost = computed(() => roomStore.isHost)
  const isPlaying = computed(() => roomStore.isPlaying)
  const showResult = ref(false)
  const settingsOpen = ref(false)
  const answerInput = ref('')
  const inputEl = ref<HTMLInputElement | null>(null)
  const chatEl = ref<HTMLElement | null>(null)
  const chatText = ref('')
  const localSubmitted = ref(false)
  const selectedIndex = ref<number | null>(null)
  const now = ref(Date.now())
  const joinAttempted = ref(false)
  const loadingRoom = ref(true)
  const roomError = ref('')
  const copyLabel = ref('复制房号')
  const works = ref<Work[]>([])
  const qtypes = ref<string[]>([])
  const subjects = ref<Subject[]>([])
  const draft = reactive<RoomConfig>({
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
  let timer: number | undefined
  let joinTimeout: number | undefined
  let lastTick = -1
  let removeErrorListener: (() => void) | undefined

  const remainingMs = computed(() => {
    if (!game.value?.deadline) return 0
    return Math.max(0, game.value.deadline - now.value)
  })
  const remainingSec = computed(() => Math.ceil(remainingMs.value / 1000))
  const extreme = computed(
    () => game.value?.mode === 'extreme' || room.value?.config?.mode === 'extreme',
  )
  const extremeRemainingMs = computed(() =>
    game.value?.endsAt ? Math.max(0, game.value.endsAt - now.value) : 0,
  )
  const extremeLabel = computed(() => {
    const total = Math.ceil(extremeRemainingMs.value / 1000)
    return `${String(Math.floor(total / 60)).padStart(2, '0')}:${String(total % 60).padStart(2, '0')}`
  })
  const totalMs = computed(
    () => (game.value?.question?.duration || game.value?.secondsPerQuestion || 20) * 1000,
  )
  const progress = computed(() =>
    Math.max(0, Math.min(1, remainingMs.value / Math.max(1, totalMs.value))),
  )
  const urgent = computed(
    () => phase.value === 'question' && remainingSec.value <= 5 && remainingSec.value > 0,
  )
  const submitted = computed(() => localSubmitted.value || Boolean(game.value?.myAnswer))
  const answeredCount = computed(() => game.value?.answeredIds.length || 0)
  const myReveal = computed(
    () => game.value?.reveal?.answers.find((a) => a.userId === auth.user?.id) || null,
  )
  const correctIndex = computed(() =>
    typeof game.value?.reveal?.correctIndex === 'number' ? game.value.reveal.correctIndex : null,
  )
  const sortedPlayers = computed(() =>
    [...(room.value?.players || [])].sort((a, b) => b.score - a.score || a.userId - b.userId),
  )
  const answeredSet = computed(() => new Set(game.value?.answeredIds || []))
  const isMyAnswerCorrect = computed(() => Boolean(myReveal.value?.correct))
  const revealCountdown = computed(() => {
    if (phase.value !== 'reveal' || !game.value?.reveal?.nextAt) return 0
    return Math.max(0, Math.ceil((game.value.reveal.nextAt - now.value) / 1000))
  })
  const roomShareURL = computed(() => `${location.origin}/room/${code.value}`)
  const chatMessages = computed(() => roomStore.chat)
  const settingsSummary = computed(() => {
    const cfg = room.value?.config
    if (!cfg) return ''
    const workCount = cfg.workIds?.length || 0
    const mode = cfg.mode === 'extreme' ? `极限 ${cfg.durationMinutes || 3} 分钟` : `${cfg.rounds} 题`
    return `${mode} · 每题 ${cfg.secondsPerQuestion}s · ${workCount ? `${workCount} 篇范围` : '全题库'}`
  })

  const timerStyle = computed(() => ({
    background: `conic-gradient(${urgent.value ? 'var(--vermilion)' : 'var(--gold)'} ${progress.value * 360}deg, rgba(255,255,255,.07) 0deg)`,
  }))

  function startClock() {
    if (timer) return
    timer = window.setInterval(() => {
      now.value = socket.serverTime()
      if (
        phase.value === 'question' &&
        !submitted.value &&
        remainingSec.value <= 5 &&
        remainingSec.value > 0
      ) {
        if (remainingSec.value !== lastTick) {
          lastTick = remainingSec.value
          sfx.tick(remainingSec.value <= 3)
        }
      }
    }, 200)
  }

  function stopClock() {
    if (timer) window.clearInterval(timer)
    timer = undefined
  }

  function joinCurrentRoom() {
    if (!socket.isOpen) return
    if (room.value?.code === code.value) {
      loadingRoom.value = false
      roomError.value = ''
      return
    }
    if (!joinAttempted.value) {
      joinAttempted.value = true
      roomStore.joinRoom(code.value)
    }
  }

  function copyRoom() {
    const text = code.value
    navigator.clipboard
      ?.writeText(text)
      .then(() => {
        copyLabel.value = '已复制'
        ui.success('房间号已复制')
        setTimeout(() => (copyLabel.value = '复制房号'), 1600)
      })
      .catch(() => ui.error('复制失败，请手动选择房号'))
  }

  function copyLink() {
    navigator.clipboard
      ?.writeText(roomShareURL.value)
      .then(() => ui.success('邀请链接已复制'))
      .catch(() => ui.warning(`邀请链接：${roomShareURL.value}`))
  }

  function toggleReady() {
    sfx.click()
    roomStore.setReady(!roomStore.isReady)
  }

  function startGame() {
    if (!roomStore.canStart) {
      ui.warning('需所有玩家在线并准备')
      return
    }
    sfx.start()
    roomStore.startGame()
  }

  function submitChoice(index: number) {
    if (phase.value !== 'question' || submitted.value) return
    if (!socket.isOpen) {
      ui.error('实时连接已断开，正在重连，请稍候')
      return
    }
    selectedIndex.value = index
    sfx.click()
    if (roomStore.submitAnswer(index, '')) localSubmitted.value = true
  }

  function submitInput() {
    if (phase.value !== 'question' || submitted.value) return
    const text = answerInput.value.trim()
    if (!text) {
      ui.warning('请先写下答案')
      return
    }
    if (!socket.isOpen) {
      ui.error('实时连接已断开，正在重连，请稍候')
      return
    }
    sfx.click()
    if (roomStore.submitAnswer(null, text)) localSubmitted.value = true
  }

  function openSettings() {
    if (!room.value) return
    Object.assign(draft, JSON.parse(JSON.stringify(room.value.config)))
    draft.maxPlayers = room.value.config.maxPlayers
    settingsOpen.value = true
  }

  function saveSettings() {
    roomStore.updateRoom(draft)
    settingsOpen.value = false
  }

  function sendChat() {
    const text = chatText.value.trim()
    if (!text) return
    roomStore.sendChat(text)
    chatText.value = ''
  }

  function leaveRoom() {
    if (isPlaying.value) {
      ui.warning('对局进行中，暂时无法离开')
      return
    }
    voice.disable()
    roomStore.leaveRoom()
    roomStore.clearRoom()
    void router.push('/')
  }

  function rematch() {
    showResult.value = false
    if (roomStore.isPlaying) return
    sfx.click()
    roomStore.setReady(true)
  }

  function dismissResult() {
    showResult.value = false
  }

  function scrollChat() {
    nextTick(() => {
      if (chatEl.value) chatEl.value.scrollTop = chatEl.value.scrollHeight
    })
  }

  function onKeydown(event: KeyboardEvent) {
    if (event.target instanceof HTMLInputElement || event.target instanceof HTMLTextAreaElement)
      return
    if (settingsOpen.value || showResult.value) return
    if (phase.value !== 'question' || submitted.value) return
    if (question.value?.mode === 'choice') {
      const key = event.key.toUpperCase()
      const index = ['A', 'B', 'C', 'D'].indexOf(key)
      if (index >= 0) {
        event.preventDefault()
        submitChoice(index)
      }
    }
  }

  watch(
    () => code.value,
    () => {
      joinAttempted.value = false
      loadingRoom.value = true
    },
  )

  watch([() => socket.isOpen, () => room.value?.code, code], () => joinCurrentRoom(), {
    immediate: true,
  })

  watch(
    () => room.value?.code,
    (value) => {
      if (value && value !== code.value) {
        void router.replace({ name: 'room', params: { code: value } })
        return
      }
      if (value === code.value) {
        loadingRoom.value = false
        roomError.value = ''
        if (joinTimeout) clearTimeout(joinTimeout)
      }
    },
    { immediate: true },
  )

  watch(
    () => game.value?.myAnswer,
    (answer) => {
      if (answer) {
        localSubmitted.value = true
        if (typeof answer.index === 'number') selectedIndex.value = answer.index
      }
    },
    { immediate: true },
  )

  watch(
    () => roomStore.questionPulse,
    () => {
      localSubmitted.value = false
      selectedIndex.value = null
      answerInput.value = ''
      lastTick = -1
      sfx.reveal()
      void nextTick(() => {
        if (question.value?.mode === 'input') inputEl.value?.focus()
      })
    },
  )

  watch(
    () => roomStore.lastReveal,
    (reveal) => {
      if (!reveal) return
      const mine = reveal.answers.find((a) => a.userId === auth.user?.id)
      if (mine?.correct) sfx.correct()
      else sfx.wrong()
    },
  )

  watch(
    () => roomStore.gameOver,
    (result) => {
      if (!result) return
      showResult.value = true
      if (result.winners.includes(auth.user?.id || 0)) {
        sfx.win()
        setTimeout(() => sfx.win(), 900)
      }
    },
  )

  watch(
    () => phase.value,
    (value) => {
      if (value === 'question') {
        localSubmitted.value = false
        selectedIndex.value = null
      }
    },
  )

  watch(
    () => chatMessages.value.length,
    () => scrollChat(),
  )

  watch(
    () => room.value?.players.length,
    () => {
      if (room.value?.players.length && room.value.players.length < 2) {
        /* 等待其他玩家 */
      }
    },
  )

  onMounted(async () => {
    startClock()
    window.addEventListener('keydown', onKeydown)
    removeErrorListener = socket.on('error', (payload) => {
      if (payload?.code === 'room_not_found' || payload?.code === 'join_failed') {
        loadingRoom.value = false
        roomError.value = payload?.message || '未能进入该房间'
      }
    })
    joinTimeout = window.setTimeout(() => {
      if (!room.value) {
        loadingRoom.value = false
        roomError.value = '未能进入该房间，可能已解散或你仍在另一场对局中。'
        ui.error('未能进入该房间，请返回大厅重试')
      }
    }, 9000)
    try {
      const [workData, typeData, subjectData] = await Promise.all([
        api.allWorks(),
        api.questionTypes(),
        api.subjects(),
      ])
      works.value = workData.items
      qtypes.value = typeData.items
      subjects.value = subjectData.items
    } catch {
      /* 设置面板可稍后加载 */
    }
    joinCurrentRoom()
  })

  onBeforeUnmount(() => {
    stopClock()
    window.removeEventListener('keydown', onKeydown)
    removeErrorListener?.()
    if (joinTimeout) clearTimeout(joinTimeout)
    voice.disable(true)
  })

  return {
    route,
    router,
    auth,
    roomStore,
    socket,
    voice,
    ui,
    code,
    room,
    game,
    question,
    phase,
    isHost,
    isPlaying,
    showResult,
    settingsOpen,
    answerInput,
    inputEl,
    chatEl,
    chatText,
    localSubmitted,
    selectedIndex,
    now,
    joinAttempted,
    loadingRoom,
    roomError,
    copyLabel,
    works,
    qtypes,
    subjects,
    draft,
    lastTick,
    remainingMs,
    remainingSec,
    extreme,
    extremeLabel,
    totalMs,
    progress,
    urgent,
    submitted,
    answeredCount,
    myReveal,
    correctIndex,
    sortedPlayers,
    answeredSet,
    isMyAnswerCorrect,
    revealCountdown,
    roomShareURL,
    chatMessages,
    settingsSummary,
    timerStyle,
    startClock,
    stopClock,
    joinCurrentRoom,
    copyRoom,
    copyLink,
    toggleReady,
    startGame,
    submitChoice,
    submitInput,
    openSettings,
    saveSettings,
    sendChat,
    leaveRoom,
    rematch,
    dismissResult,
    scrollChat,
    onKeydown,
  }
}
