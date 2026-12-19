import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import type { ChatMessage, GameOverPayload, RevealView, RoomSummary, RoomView, User } from '@/types'
import { useSocketStore } from '@/lib/socket'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'

export const useRoomStore = defineStore('room', () => {
  const socket = useSocketStore()
  const auth = useAuthStore()
  const ui = useUIStore()

  const room = ref<RoomView | null>(null)
  const rooms = ref<RoomSummary[]>([])
  const chat = ref<ChatMessage[]>([])
  const lastReveal = ref<RevealView | null>(null)
  const lastRevealIndex = ref(0)
  const gameOver = ref<GameOverPayload | null>(null)
  const answeredIds = ref<number[]>([])
  const online = ref(0)
  const questionPulse = ref(0)
  const initialized = ref(false)
  let unsubscribers: Array<() => void> = []

  const myPlayer = computed(
    () => room.value?.players.find((p) => p.userId === auth.user?.id) || null,
  )
  const isHost = computed(() => room.value?.hostId === auth.user?.id)
  const isReady = computed(() => Boolean(myPlayer.value?.ready))
  const isPlaying = computed(() => room.value?.status === 'playing')
  const game = computed(() => room.value?.game || null)
  const canStart = computed(() => {
    if (!room.value || !isHost.value || room.value.status !== 'waiting') return false
    return room.value.players.length >= 2 && room.value.players.every((p) => p.ready && p.online)
  })

  function init() {
    if (initialized.value) return
    initialized.value = true
    unsubscribers = [
      socket.on('room_state', (payload) => {
        const next = (payload?.room || null) as RoomView | null
        if (!next) {
          if (room.value) {
            room.value = null
            window.dispatchEvent(new CustomEvent('wenmo:room-left'))
          }
          return
        }
        if (next.config) {
          next.config.subject = next.config.subject || 'chinese'
          next.config.maxLevel = next.config.maxLevel || 0
          next.config.workIds = next.config.workIds || []
          next.config.qtypes = next.config.qtypes || []
          next.config.difficulty = next.config.difficulty || []
        }
        const codeChanged = room.value?.code !== next.code
        if (codeChanged) {
          chat.value = []
          gameOver.value = null
          lastReveal.value = null
          addSystem(`进入「${next.code}」号房间`)
        }
        room.value = next
        answeredIds.value = next.game?.answeredIds || []
      }),
      socket.on('room_list_data', (payload) => {
        rooms.value = payload?.rooms || []
      }),
      socket.on('chat_message', (payload: ChatMessage) => {
        chat.value.push(payload)
        if (chat.value.length > 200) chat.value.splice(0, chat.value.length - 200)
      }),
      socket.on('answer_status', (payload) => {
        answeredIds.value = payload?.answeredIds || []
      }),
      socket.on('question_result', (payload) => {
        lastReveal.value = payload?.reveal || null
        lastRevealIndex.value = payload?.index || 0
        answeredIds.value = []
      }),
      socket.on('question', () => {
        lastReveal.value = null
        questionPulse.value += 1
      }),
      socket.on('game_start', () => {
        gameOver.value = null
        lastReveal.value = null
      }),
      socket.on('game_over', (payload: GameOverPayload) => {
        gameOver.value = payload
        lastReveal.value = null
      }),
      socket.on('online_count', (payload) => {
        online.value = Number(payload?.count || 0)
      }),
      socket.on('error', (payload) => {
        if (payload?.message) ui.error(payload.message)
      }),
      socket.on('toast', (payload) => {
        if (payload?.message) ui.toast(payload.message, payload.level || 'info')
      }),
      socket.on('connected', (payload) => {
        if (payload?.user) auth.user = payload.user as User
        if (payload?.roomCode && !room.value) socket.send('sync')
      }),
      socket.on('open', () => {
        socket.send('sync')
        requestRoomList()
      }),
    ]
  }

  function dispose() {
    unsubscribers.forEach((fn) => fn())
    unsubscribers = []
    initialized.value = false
  }

  function addSystem(content: string) {
    chat.value.push({
      userId: 0,
      nickname: '系统',
      avatar: '',
      content,
      time: Date.now(),
      system: true,
    })
  }

  function createRoom(config: {
    maxPlayers: number
    rounds: number
    secondsPerQuestion: number
    mode?: string
    durationMinutes?: number
    subject?: string
    maxLevel?: number
    workIds?: number[]
    qtypes?: string[]
    difficulty?: number[]
  }) {
    if (!socket.send('create_room', config)) {
      ui.error('实时连接尚未就绪，请稍候')
      return false
    }
    return true
  }

  function quickMatch() {
    if (!socket.send('quick_match')) {
      ui.error('实时连接尚未就绪，请稍候')
      return false
    }
    return true
  }

  function joinRoom(code: string) {
    if (!socket.send('join_room', { code: code.toUpperCase().trim() })) {
      ui.error('实时连接尚未就绪，请稍候')
      return false
    }
    return true
  }

  function leaveRoom() {
    socket.send('leave_room')
  }

  function setReady(ready: boolean) {
    socket.send('ready', { ready })
  }

  function updateRoom(config: {
    maxPlayers: number
    rounds: number
    secondsPerQuestion: number
    mode?: string
    durationMinutes?: number
    subject?: string
    maxLevel?: number
    workIds?: number[]
    qtypes?: string[]
    difficulty?: number[]
  }) {
    socket.send('update_room', config)
  }

  function startGame() {
    socket.send('start_game')
  }

  function submitAnswer(index: number | null, text: string) {
    return socket.send('answer', { index, text })
  }

  function sendChat(content: string) {
    const clean = content.trim()
    if (!clean) return
    socket.send('chat', { content: clean })
  }

  function requestRoomList() {
    socket.send('room_list')
  }

  function resetGameOver() {
    gameOver.value = null
  }

  function clearRoom() {
    room.value = null
    chat.value = []
    gameOver.value = null
    lastReveal.value = null
    answeredIds.value = []
  }

  return {
    room,
    rooms,
    chat,
    lastReveal,
    lastRevealIndex,
    gameOver,
    answeredIds,
    online,
    questionPulse,
    myPlayer,
    isHost,
    isReady,
    isPlaying,
    game,
    canStart,
    init,
    dispose,
    createRoom,
    quickMatch,
    joinRoom,
    leaveRoom,
    setReady,
    updateRoom,
    startGame,
    submitAnswer,
    sendChat,
    requestRoomList,
    resetGameOver,
    clearRoom,
  }
})
