<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useRoomStore } from '@/stores/room'
import { useSocketStore } from '@/lib/socket'
import { useVoiceStore } from '@/stores/voice'
import { useUIStore } from '@/stores/ui'
import { sfx } from '@/lib/sfx'
import type { RoomConfig, Subject, Work } from '@/types'
import { api } from '@/lib/api'
import BaseModal from '@/components/BaseModal.vue'
import RoomSettingsForm from '@/components/RoomSettingsForm.vue'
import VoicePanel from '@/components/VoicePanel.vue'
import PlayerAvatar from '@/components/PlayerAvatar.vue'
import GameResult from '@/components/GameResult.vue'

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
  return `${cfg.rounds} 题 · 每题 ${cfg.secondsPerQuestion}s · ${workCount ? `${workCount} 篇范围` : '全题库'}`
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
      api.works({ pageSize: 100 }),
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
</script>

<template>
  <div class="page room-page">
    <div class="container">
      <div v-if="!room && !loadingRoom" class="room-error panel">
        <span class="error-mark">误</span>
        <h2>未能加入</h2>
        <p>{{ roomError || '房间可能已解散，或你仍在另一场对局中。' }}</p>
        <div class="error-actions">
          <button
            v-if="!socket.isOpen"
            type="button"
            class="btn btn-sm btn-ghost"
            @click="socket.connect()"
          >
            重连
          </button>
          <RouterLink to="/" class="btn btn-sm">返回大厅</RouterLink>
        </div>
      </div>
      <div v-else-if="!room && loadingRoom" class="loading-room">
        <div class="loading-seal"><span>语</span></div>
        <p>正在进入房间…</p>
        <button
          v-if="!socket.isOpen"
          type="button"
          class="btn btn-sm btn-ghost"
          @click="socket.connect()"
        >
          重新连接
        </button>
      </div>

      <template v-else-if="room">
        <header class="room-bar">
          <div class="room-ident">
            <RouterLink to="/" class="back-link" title="返回大厅" @click.prevent="leaveRoom"
              >←</RouterLink
            >
            <div>
              <div class="room-title-line">
                <h1>{{ isPlaying ? '答题中' : '等待开始' }}</h1>
                <span class="status-pill" :class="{ playing: isPlaying }">
                  <i />{{ isPlaying ? '对局中' : '等待中' }}
                </span>
              </div>
              <div class="room-subline">
                <button type="button" class="room-code-btn" @click="copyRoom">
                  <span>{{ code }}</span>
                  <small>{{ copyLabel }}</small>
                </button>
                <span class="dot-sep">·</span>
                <span>{{ room.players.length }} / {{ room.config.maxPlayers }} 人</span>
                <span class="dot-sep">·</span>
                <span>{{ settingsSummary }}</span>
              </div>
            </div>
          </div>
          <div class="room-actions">
            <button type="button" class="icon-btn" title="复制邀请链接" @click="copyLink">⧉</button>
            <button
              v-if="!isPlaying"
              type="button"
              class="btn btn-sm btn-ghost leave-btn"
              @click="leaveRoom"
            >
              离开
            </button>
            <button
              v-else
              type="button"
              class="btn btn-sm btn-ghost"
              disabled
              title="对局中不可离开"
            >
              对局中
            </button>
          </div>
        </header>

        <div v-if="!isPlaying" class="waiting-layout">
          <section class="waiting-main">
            <div class="waiting-head">
              <div>
                <span class="eyebrow">房间里</span>
                <h2>房间里的玩家</h2>
                <p>所有人准备好，房主就可以开始。</p>
              </div>
              <div class="waiting-actions">
                <button
                  v-if="isHost"
                  type="button"
                  class="btn btn-sm btn-ghost"
                  @click="openSettings"
                >
                  房间设置
                </button>
                <button
                  type="button"
                  class="btn btn-sm"
                  :class="{ 'btn-secondary': !roomStore.isReady }"
                  @click="toggleReady"
                >
                  {{ roomStore.isReady ? '取消准备' : '准备就绪' }}
                </button>
                <button
                  v-if="isHost"
                  type="button"
                  class="btn btn-sm"
                  :disabled="!roomStore.canStart"
                  @click="startGame"
                >
                  开始游戏
                </button>
              </div>
            </div>

            <div class="player-grid">
              <div
                v-for="(player, index) in room.players"
                :key="player.userId"
                class="seat-card"
                :class="{
                  self: player.userId === auth.user?.id,
                  ready: player.ready,
                  offline: !player.online,
                }"
                :style="{ '--i': index }"
              >
                <div class="seat-top">
                  <span class="seat-index">玩家 {{ String(index + 1).padStart(2, '0') }}</span>
                  <span v-if="player.host" class="chip chip-gold">房主</span>
                  <span v-else-if="player.ready" class="chip chip-jade">已准备</span>
                  <span v-else class="chip">未准备</span>
                </div>
                <div
                  class="seat-avatar"
                  :class="{ speaking: (voice.levels[player.userId] ?? 0) > 0.08 }"
                >
                  <PlayerAvatar
                    :id="player.userId"
                    :nickname="player.nickname"
                    :avatar="player.avatar"
                    :size="72"
                    :speaking="
                      (voice.levels[player.userId] ?? 0) > 0.08 ||
                      (player.userId === auth.user?.id && voice.micLevel > 0.08)
                    "
                    :online="player.online"
                  />
                </div>
                <RouterLink
                  v-if="!player.isGuest"
                  :to="`/users/${player.userId}`"
                  class="seat-name"
                >
                  <strong
                    >{{ player.nickname
                    }}<em v-if="player.userId === auth.user?.id">（我）</em></strong
                  >
                </RouterLink>
                <strong v-else
                  >{{ player.nickname
                  }}<em v-if="player.userId === auth.user?.id">（我）</em></strong
                >
                <span class="seat-user">@{{ player.username }}</span>
                <span v-if="player.ipLocation" class="seat-ip"
                  >IP属地：{{ player.ipLocation }}</span
                >
                <span class="seat-state">
                  <i :class="{ on: player.online }" />{{
                    player.online ? (player.ready ? '已准备' : '等待准备') : '暂离'
                  }}
                </span>
              </div>

              <div
                v-for="n in Math.max(0, room.config.maxPlayers - room.players.length)"
                :key="`empty-${n}`"
                class="seat-card empty-seat"
              >
                <div class="empty-seat-mark">＋</div>
                <span>空位</span>
                <small>分享房间号 {{ code }}</small>
              </div>
            </div>

            <div class="waiting-info-grid">
              <div class="info-card panel-flat">
                <span class="info-label">本局题量</span>
                <b>{{ room.config.rounds }}<small> 题</small></b>
                <span class="info-desc">随机抽题 · 服务端判分</span>
              </div>
              <div class="info-card panel-flat">
                <span class="info-label">每题时限</span>
                <b>{{ room.config.secondsPerQuestion }}<small> 秒</small></b>
                <span class="info-desc">答得越快，速度加成越高</span>
              </div>
              <div class="info-card panel-flat">
                <span class="info-label">题库范围</span>
                <b
                  >{{ room.config.workIds?.length || 0 || '全'
                  }}<small>{{ room.config.workIds?.length ? ' 篇' : ' 库' }}</small></b
                >
                <span class="info-desc">{{
                  room.config.qtypes?.length
                    ? room.config.qtypes.slice(0, 2).join(' / ')
                    : '不限题型'
                }}</span>
              </div>
              <div class="info-card panel-flat">
                <span class="info-label">难度</span>
                <b
                  >{{ room.config.difficulty?.length ? room.config.difficulty.length : '全'
                  }}<small> 档</small></b
                >
                <span class="info-desc">简单 / 中等 / 困难</span>
              </div>
            </div>

            <div class="waiting-tip">
              <span class="tip-mark">声</span>
              <p>
                语音会先尝试 P2P 直连；网络不支持的话，会自动切到服务器中继，大家照样能听见彼此。
              </p>
            </div>
          </section>

          <aside class="waiting-side">
            <VoicePanel />
            <div class="chat-panel">
              <div class="chat-head">
                <span>房间聊天</span>
                <small>{{ room.players.length }} 人在线</small>
              </div>
              <div ref="chatEl" class="chat-body">
                <div
                  v-for="(msg, index) in chatMessages"
                  :key="`${msg.time}-${index}`"
                  class="chat-msg"
                  :class="{ system: msg.system, self: msg.userId === auth.user?.id }"
                >
                  <template v-if="msg.system">
                    <span class="system-text">{{ msg.content }}</span>
                  </template>
                  <template v-else>
                    <PlayerAvatar
                      :id="msg.userId"
                      :nickname="msg.nickname"
                      :avatar="msg.avatar"
                      :size="26"
                      :ring="false"
                    />
                    <div>
                      <RouterLink
                        v-if="!msg.isGuest"
                        :to="`/users/${msg.userId}`"
                        class="chat-name"
                      >
                        {{ msg.nickname
                        }}<small v-if="msg.ipLocation"> · {{ msg.ipLocation }}</small>
                      </RouterLink>
                      <span v-else class="chat-name"
                        >{{ msg.nickname
                        }}<small v-if="msg.ipLocation"> · {{ msg.ipLocation }}</small></span
                      >
                      <p>{{ msg.content }}</p>
                    </div>
                  </template>
                </div>
                <div v-if="!chatMessages.length" class="chat-empty">和大家说点什么吧</div>
              </div>
              <form class="chat-form" @submit.prevent="sendChat">
                <input v-model="chatText" maxlength="200" placeholder="说点什么…" />
                <button type="submit" class="send-btn" title="发送">↑</button>
              </form>
            </div>
          </aside>
        </div>

        <div v-else-if="game" class="play-layout">
          <aside class="score-side">
            <div class="score-head">
              <span class="eyebrow">实时比分</span>
              <span class="round-count">{{ game.index }} / {{ game.total }}</span>
            </div>
            <div class="score-list">
              <div
                v-for="(player, index) in sortedPlayers"
                :key="player.userId"
                class="score-row"
                :class="{
                  self: player.userId === auth.user?.id,
                  answered: answeredSet.has(player.userId),
                }"
              >
                <span class="score-rank">{{ String(index + 1).padStart(2, '0') }}</span>
                <PlayerAvatar
                  :id="player.userId"
                  :nickname="player.nickname"
                  :avatar="player.avatar"
                  :size="38"
                  :speaking="(voice.levels[player.userId] ?? 0) > 0.08"
                  :online="player.online"
                />
                <div class="score-info">
                  <span>{{ player.nickname }}</span>
                  <small>{{ answeredSet.has(player.userId) ? '已作答' : '思考中' }}</small>
                </div>
                <b>{{ player.score }}</b>
              </div>
            </div>
            <div class="score-foot">
              <span>答题进度 {{ answeredCount }} / {{ room.players.length }}</span>
              <div class="progress-dots">
                <i
                  v-for="p in room.players"
                  :key="p.userId"
                  :class="{ on: answeredSet.has(p.userId) }"
                />
              </div>
            </div>
          </aside>

          <section class="question-stage">
            <div class="question-topbar">
              <div class="q-progress">
                <span>第 {{ game.index }} 题</span>
                <div class="q-progress-line">
                  <i :style="{ width: `${(game.index / game.total) * 100}%` }" />
                </div>
                <span class="q-total">共 {{ game.total }} 题</span>
              </div>
              <div class="timer-wrap" :class="{ urgent, reveal: phase === 'reveal' }">
                <div class="timer-ring" :style="timerStyle">
                  <div class="timer-inner">
                    <b>{{ phase === 'reveal' ? revealCountdown : remainingSec }}</b>
                    <small>{{ phase === 'reveal' ? '秒后继续' : '秒' }}</small>
                  </div>
                </div>
              </div>
            </div>

            <Transition name="pop" mode="out-in">
              <article :key="game.question?.id || game.index" class="question-card panel">
                <div class="q-meta">
                  <span class="q-type">{{ question?.qtype }}</span>
                  <span class="q-work">{{ question?.workTitle }}</span>
                  <span class="q-diff">
                    <i v-for="n in 3" :key="n" :class="{ lit: n <= (question?.difficulty || 1) }" />
                  </span>
                  <span class="q-mode">{{
                    question?.mode === 'input' ? '输入作答' : '选择作答'
                  }}</span>
                </div>

                <h2 class="q-text">{{ question?.question }}</h2>

                <div v-if="phase === 'question'">
                  <div v-if="question?.mode === 'choice'" class="options">
                    <button
                      v-for="(option, index) in question.options"
                      :key="index"
                      type="button"
                      class="option"
                      :class="{
                        selected: selectedIndex === index,
                        submitted: submitted,
                      }"
                      :disabled="submitted"
                      @click="submitChoice(index)"
                    >
                      <span class="option-key">{{ String.fromCharCode(65 + index) }}</span>
                      <span class="option-text">{{ option }}</span>
                      <span v-if="selectedIndex === index && submitted" class="option-state"
                        >已提交</span
                      >
                    </button>
                  </div>

                  <form v-else class="input-answer" @submit.prevent="submitInput">
                    <div class="answer-input-wrap">
                      <span class="input-prefix">答</span>
                      <input
                        ref="inputEl"
                        v-model="answerInput"
                        :disabled="submitted"
                        placeholder="写下你的答案，支持同义表达"
                        maxlength="120"
                        autocomplete="off"
                      />
                      <button type="submit" class="btn" :disabled="submitted">提交</button>
                    </div>
                    <p class="input-hint">标点与空格不影响判分，答案由服务端校验。</p>
                  </form>

                  <div v-if="submitted" class="waiting-answer">
                    <span class="pulse-dot" />
                    已提交，等待其他玩家提交…
                    <span class="muted">{{ answeredCount }} / {{ room.players.length }}</span>
                  </div>
                </div>

                <div v-else class="reveal-block">
                  <div class="reveal-head">
                    <span class="verdict" :class="isMyAnswerCorrect ? 'good' : 'bad'">
                      {{ isMyAnswerCorrect ? '答对了' : '答错了' }}
                    </span>
                    <span v-if="myReveal" class="points">+{{ myReveal.points }} 分</span>
                    <span class="next-count">下一题 {{ revealCountdown }}s</span>
                  </div>

                  <div v-if="question?.mode === 'choice'" class="options reveal-options">
                    <div
                      v-for="(option, index) in question.options"
                      :key="index"
                      class="option"
                      :class="{
                        correct: index === correctIndex,
                        wrong: index === selectedIndex && index !== correctIndex,
                        dimmed: index !== correctIndex && index !== selectedIndex,
                      }"
                    >
                      <span class="option-key">{{ String.fromCharCode(65 + index) }}</span>
                      <span class="option-text">{{ option }}</span>
                      <span v-if="index === correctIndex" class="option-state">正确答案</span>
                      <span v-else-if="index === selectedIndex" class="option-state wrong-mark"
                        >你的选择</span
                      >
                    </div>
                  </div>
                  <div v-else class="input-reveal">
                    <div>
                      <small>参考答案</small>
                      <strong>{{ game.reveal?.correctText }}</strong>
                    </div>
                    <div>
                      <small>你的答案</small>
                      <span :class="isMyAnswerCorrect ? 'jade' : 'vermilion'">{{
                        myReveal?.answerText || '未作答'
                      }}</span>
                    </div>
                  </div>

                  <div class="explanation">
                    <span class="exp-label">解</span>
                    <p>{{ game.reveal?.explanation }}</p>
                  </div>

                  <div class="reveal-players">
                    <div
                      v-for="ans in game.reveal?.answers"
                      :key="ans.userId"
                      class="reveal-player"
                      :class="{ correct: ans.correct }"
                    >
                      <PlayerAvatar
                        :id="ans.userId"
                        :nickname="ans.nickname"
                        :avatar="ans.avatar"
                        :size="26"
                        :ring="false"
                      />
                      <span class="rp-name">{{ ans.nickname }}</span>
                      <span class="rp-answer">{{ ans.answerText || '未作答' }}</span>
                      <b>{{ ans.correct ? `+${ans.points}` : '+0' }}</b>
                    </div>
                  </div>
                </div>
              </article>
            </Transition>
          </section>

          <aside class="play-side">
            <VoicePanel />
            <div class="chat-panel">
              <div class="chat-head">
                <span>房间聊天</span>
                <small>{{ room.players.length }} 人</small>
              </div>
              <div ref="chatEl" class="chat-body">
                <div
                  v-for="(msg, index) in chatMessages"
                  :key="`${msg.time}-${index}`"
                  class="chat-msg"
                  :class="{ system: msg.system, self: msg.userId === auth.user?.id }"
                >
                  <template v-if="msg.system">
                    <span class="system-text">{{ msg.content }}</span>
                  </template>
                  <template v-else>
                    <PlayerAvatar
                      :id="msg.userId"
                      :nickname="msg.nickname"
                      :avatar="msg.avatar"
                      :size="26"
                      :ring="false"
                    />
                    <div>
                      <RouterLink
                        v-if="!msg.isGuest"
                        :to="`/users/${msg.userId}`"
                        class="chat-name"
                      >
                        {{ msg.nickname
                        }}<small v-if="msg.ipLocation"> · {{ msg.ipLocation }}</small>
                      </RouterLink>
                      <span v-else class="chat-name"
                        >{{ msg.nickname
                        }}<small v-if="msg.ipLocation"> · {{ msg.ipLocation }}</small></span
                      >
                      <p>{{ msg.content }}</p>
                    </div>
                  </template>
                </div>
                <div v-if="!chatMessages.length" class="chat-empty">还没人说话，来打个招呼</div>
              </div>
              <form class="chat-form" @submit.prevent="sendChat">
                <input v-model="chatText" maxlength="200" placeholder="说点什么…" />
                <button type="submit" class="send-btn">↑</button>
              </form>
            </div>
          </aside>
        </div>
      </template>
    </div>

    <BaseModal :open="settingsOpen" title="房间设置" width="620px" @close="settingsOpen = false">
      <RoomSettingsForm
        v-model="draft"
        :works="works"
        :qtypes="qtypes"
        :subjects="subjects"
      />
      <template #footer>
        <button type="button" class="btn btn-ghost" @click="settingsOpen = false">取消</button>
        <button type="button" class="btn" @click="saveSettings">保存设置</button>
      </template>
    </BaseModal>

    <GameResult
      v-if="roomStore.gameOver && showResult"
      :result="roomStore.gameOver"
      :room-code="code"
      @close="dismissResult"
      @leave="leaveRoom"
      @rematch="rematch"
    />
  </div>
</template>

<style scoped>
.room-page {
  padding-top: calc(var(--header-h) + 1.5rem);
}

.room-error {
  max-width: 460px;
  margin: 8vh auto;
  padding: 2rem;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.65rem;
  text-align: center;
}

.error-mark {
  width: 48px;
  height: 48px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  border: 1px solid rgba(226, 107, 91, 0.3);
  background: rgba(226, 107, 91, 0.08);
  color: #ffb3a7;
  font-family: var(--font-display);
  font-size: 1.1rem;
}

.room-error h2 {
  margin: 0.3rem 0 0;
  font-family: var(--font-display);
  font-size: 1.35rem;
  font-weight: 500;
  letter-spacing: 0.08em;
}

.room-error p {
  margin: 0;
  color: var(--muted);
  font-size: 0.7rem;
  line-height: 1.7;
}

.error-actions {
  display: flex;
  gap: 0.5rem;
  margin-top: 0.4rem;
}

.loading-room {
  min-height: 60vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 1rem;
}

.loading-seal {
  width: 72px;
  height: 72px;
  display: grid;
  place-items: center;
  border-radius: 14px;
  background: linear-gradient(145deg, #35d0a2, #0b9474);
  color: #f8e6c7;
  font-family: var(--font-display);
  font-size: 2rem;
  animation: pulse-glow 1.8s infinite;
}

.loading-room p {
  color: var(--muted);
  font-size: 0.74rem;
  letter-spacing: 0.12em;
}

.room-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  padding-bottom: 1rem;
  border-bottom: 1px solid var(--border);
  margin-bottom: 1.2rem;
}

.room-ident {
  display: flex;
  align-items: center;
  gap: 0.9rem;
}

.back-link {
  width: 34px;
  height: 34px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  border: 1px solid var(--border);
  color: var(--muted);
  font-size: 1rem;
}

.back-link:hover {
  color: var(--gold-bright);
  border-color: var(--border-strong);
}

.room-title-line {
  display: flex;
  align-items: center;
  gap: 0.7rem;
}

.room-title-line h1 {
  margin: 0;
  font-family: var(--font-display);
  font-size: 1.5rem;
  font-weight: 600;
  letter-spacing: 0.14em;
}

.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.2rem 0.55rem;
  border-radius: 999px;
  border: 1px solid rgba(18, 163, 124, 0.22);
  color: var(--gold);
  font-size: 0.58rem;
}

.status-pill i {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--gold);
}

.status-pill.playing {
  color: var(--jade);
  border-color: rgba(105, 198, 164, 0.25);
}

.status-pill.playing i {
  background: var(--jade);
  box-shadow: 0 0 7px var(--jade);
  animation: pulse-glow 1.2s infinite;
}

.room-subline {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  margin-top: 0.3rem;
  color: var(--muted);
  font-size: 0.65rem;
  flex-wrap: wrap;
}

.room-code-btn {
  display: inline-flex;
  align-items: baseline;
  gap: 0.4rem;
  color: var(--gold);
  font-family: var(--font-display);
  letter-spacing: 0.2em;
  font-size: 0.8rem;
}

.room-code-btn small {
  color: var(--muted);
  font-family: var(--font-body);
  font-size: 0.55rem;
  letter-spacing: 0.02em;
}

.dot-sep {
  color: rgba(18, 163, 124, 0.3);
}

.room-actions {
  display: flex;
  align-items: center;
  gap: 0.45rem;
}

.waiting-layout,
.play-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 330px;
  gap: 1rem;
  align-items: start;
}

.waiting-main {
  padding: 1.4rem;
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  background: rgba(10, 15, 25, 0.5);
  backdrop-filter: blur(12px);
}

.waiting-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
}

.waiting-head h2 {
  margin: 0.3rem 0 0.2rem;
  font-family: var(--font-display);
  font-size: 1.5rem;
  font-weight: 600;
  letter-spacing: 0.1em;
}

.waiting-head p {
  margin: 0;
  color: var(--muted);
  font-size: 0.7rem;
}

.waiting-actions {
  display: flex;
  gap: 0.45rem;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.player-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0.8rem;
  margin-top: 1.5rem;
}

.seat-card {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.35rem;
  padding: 1.1rem 0.8rem 0.9rem;
  border: 1px solid var(--border);
  border-radius: 14px;
  background: linear-gradient(160deg, rgba(27, 39, 60, 0.42), rgba(8, 13, 22, 0.55));
  animation: rise-in 0.4s calc(var(--i) * 0.06s) both;
  transition:
    border-color 0.25s,
    background 0.25s;
}

.seat-card.self {
  border-color: rgba(18, 163, 124, 0.32);
  background: linear-gradient(160deg, rgba(18, 163, 124, 0.07), rgba(8, 13, 22, 0.55));
}

.seat-card.ready {
  border-color: rgba(105, 198, 164, 0.2);
}

.seat-card.offline {
  opacity: 0.55;
}

.seat-top {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 0.4rem;
}

.seat-index {
  color: var(--muted);
  font-size: 0.55rem;
  letter-spacing: 0.1em;
}

.seat-avatar {
  position: relative;
  display: grid;
  place-items: center;
  padding: 4px;
  border-radius: 50%;
  border: 1px solid transparent;
  transition: all 0.2s;
}

.seat-avatar.speaking {
  border-color: rgba(105, 198, 164, 0.4);
  box-shadow: 0 0 22px rgba(105, 198, 164, 0.12);
}

.seat-card strong {
  font-family: var(--font-display);
  font-size: 0.82rem;
  font-weight: 500;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.seat-card strong em {
  font-style: normal;
  color: var(--gold-dim);
  font-size: 0.6rem;
}

.seat-user {
  color: var(--muted);
  font-size: 0.56rem;
}

.seat-name {
  display: block;
  max-width: 100%;
  color: inherit;
}

.seat-name:hover {
  color: var(--gold-bright);
}

.seat-ip {
  color: var(--muted);
  opacity: 0.78;
  font-size: 0.52rem;
}

.seat-state {
  display: flex;
  align-items: center;
  gap: 0.3rem;
  margin-top: 0.2rem;
  color: var(--muted);
  font-size: 0.58rem;
}

.seat-state i {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: var(--muted);
}

.seat-state i.on {
  background: var(--jade);
}

.empty-seat {
  justify-content: center;
  border-style: dashed;
  background: rgba(255, 255, 255, 0.008);
  min-height: 175px;
}

.empty-seat-mark {
  font-family: var(--font-display);
  font-size: 2rem;
  color: rgba(18, 163, 124, 0.12);
}

.empty-seat span {
  color: var(--muted);
  font-size: 0.68rem;
}

.empty-seat small {
  color: #8fa298;
  font-size: 0.55rem;
}

.waiting-info-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0.6rem;
  margin-top: 1.4rem;
}

.info-card {
  padding: 0.78rem;
}

.info-label {
  display: block;
  color: var(--muted);
  font-size: 0.58rem;
  letter-spacing: 0.08em;
}

.info-card b {
  display: block;
  margin: 0.3rem 0 0.15rem;
  font-family: var(--font-display);
  font-size: 1.5rem;
  font-weight: 500;
  color: var(--gold-bright);
}

.info-card b small {
  color: var(--muted);
  font-family: var(--font-body);
  font-size: 0.55rem;
}

.info-desc {
  color: var(--muted);
  font-size: 0.55rem;
}

.waiting-tip {
  display: flex;
  align-items: flex-start;
  gap: 0.7rem;
  margin-top: 1.1rem;
  padding: 0.8rem;
  border: 1px dashed var(--border);
  border-radius: 10px;
}

.tip-mark {
  flex: none;
  width: 24px;
  height: 24px;
  display: grid;
  place-items: center;
  border-radius: 6px;
  background: rgba(18, 163, 124, 0.08);
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.65rem;
}

.waiting-tip p {
  margin: 0;
  color: var(--muted);
  font-size: 0.66rem;
  line-height: 1.7;
}

.waiting-side,
.play-side {
  display: flex;
  flex-direction: column;
  gap: 0.8rem;
  position: sticky;
  top: calc(var(--header-h) + 1rem);
}

.chat-panel {
  display: flex;
  flex-direction: column;
  height: 360px;
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  background: rgba(8, 13, 22, 0.55);
  overflow: hidden;
}

.chat-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.75rem 0.9rem;
  border-bottom: 1px solid var(--border);
  color: var(--text-soft);
  font-family: var(--font-display);
  font-size: 0.75rem;
  letter-spacing: 0.1em;
}

.chat-head small {
  color: var(--muted);
  font-family: var(--font-body);
  font-size: 0.55rem;
}

.chat-body {
  flex: 1;
  overflow-y: auto;
  padding: 0.65rem;
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.chat-msg {
  display: flex;
  align-items: flex-start;
  gap: 0.45rem;
  animation: fade-in 0.25s ease;
}

.chat-msg > div {
  min-width: 0;
}

.chat-name {
  color: var(--gold-dim);
  font-size: 0.56rem;
}

a.chat-name:hover {
  color: var(--gold-bright);
}

.chat-name small {
  color: var(--muted);
  font-size: 0.5rem;
}

.chat-msg p {
  margin: 0.12rem 0 0;
  padding: 0.38rem 0.55rem;
  border-radius: 0 8px 8px 8px;
  background: rgba(255, 255, 255, 0.035);
  color: var(--text-soft);
  font-size: 0.68rem;
  line-height: 1.5;
  word-break: break-word;
}

.chat-msg.self p {
  background: rgba(18, 163, 124, 0.09);
  color: var(--paper);
}

.chat-msg.system {
  justify-content: center;
}

.system-text {
  padding: 0.18rem 0.5rem;
  border-radius: 999px;
  background: rgba(18, 163, 124, 0.035);
  color: #6f8277;
  font-size: 0.56rem;
  text-align: center;
}

.chat-empty {
  color: #95a69c;
  font-size: 0.62rem;
  text-align: center;
  margin: auto;
}

.chat-form {
  display: flex;
  gap: 0.35rem;
  padding: 0.55rem;
  border-top: 1px solid var(--border);
}

.chat-form input {
  padding: 0.45rem 0.6rem;
  font-size: 0.68rem;
  border-radius: 7px;
}

.send-btn {
  flex: none;
  width: 30px;
  height: 30px;
  border-radius: 7px;
  background: rgba(18, 163, 124, 0.12);
  color: var(--gold);
  border: 1px solid rgba(18, 163, 124, 0.2);
}

.send-btn:hover {
  background: rgba(18, 163, 124, 0.2);
}

.play-layout {
  grid-template-columns: 230px minmax(0, 1fr) 300px;
}

.score-side {
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  background: rgba(8, 13, 22, 0.55);
  overflow: hidden;
  position: sticky;
  top: calc(var(--header-h) + 1rem);
}

.score-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.85rem 0.9rem;
  border-bottom: 1px solid var(--border);
}

.round-count {
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.7rem;
}

.score-list {
  padding: 0.5rem;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.score-row {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.45rem 0.35rem;
  border-radius: 8px;
  transition: background 0.2s;
}

.score-row.self {
  background: rgba(18, 163, 124, 0.06);
}

.score-row.answered {
  background: rgba(105, 198, 164, 0.03);
}

.score-rank {
  width: 18px;
  color: var(--muted);
  font-family: var(--font-display);
  font-size: 0.58rem;
}

.score-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.score-info span {
  color: var(--text-soft);
  font-size: 0.68rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.score-info small {
  color: var(--muted);
  font-size: 0.53rem;
}

.score-row b {
  color: var(--gold-bright);
  font-family: var(--font-display);
  font-size: 0.82rem;
  font-weight: 500;
}

.score-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.7rem 0.8rem;
  border-top: 1px solid var(--border);
  color: var(--muted);
  font-size: 0.56rem;
}

.progress-dots {
  display: flex;
  gap: 3px;
}

.progress-dots i {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.12);
}

.progress-dots i.on {
  background: var(--jade);
}

.question-stage {
  min-width: 0;
}

.question-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 0.8rem;
  padding: 0 0.2rem;
}

.q-progress {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 0.7rem;
  color: var(--muted);
  font-size: 0.62rem;
}

.q-progress-line {
  flex: 1;
  height: 2px;
  border-radius: 2px;
  background: rgba(255, 255, 255, 0.08);
  overflow: hidden;
}

.q-progress-line i {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, var(--gold-dim), var(--gold-bright));
  transition: width 0.4s ease;
}

.q-total {
  white-space: nowrap;
}

.timer-wrap {
  flex: none;
}

.timer-ring {
  width: 54px;
  height: 54px;
  border-radius: 50%;
  padding: 3px;
  transition: background 0.2s;
}

.timer-inner {
  width: 100%;
  height: 100%;
  border-radius: 50%;
  background: var(--ink-900);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.timer-inner b {
  font-family: var(--font-display);
  font-size: 1rem;
  font-weight: 500;
  color: var(--gold-bright);
}

.timer-inner small {
  color: var(--muted);
  font-size: 0.46rem;
  margin-top: 0.15rem;
}

.timer-wrap.urgent .timer-inner b {
  color: #ff9e8d;
  animation: pulse-glow 0.8s infinite;
}

.timer-wrap.reveal .timer-ring {
  background: conic-gradient(rgba(105, 198, 164, 0.6) 360deg, transparent 0) !important;
}

.question-card {
  padding: clamp(1.2rem, 3vw, 2.1rem);
  background:
    radial-gradient(circle at 100% 0%, rgba(18, 163, 124, 0.06), transparent 40%),
    linear-gradient(160deg, rgba(23, 34, 53, 0.85), rgba(8, 13, 22, 0.9));
  min-height: 480px;
}

.q-meta {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  flex-wrap: wrap;
}

.q-type {
  padding: 0.24rem 0.55rem;
  border-radius: 5px;
  color: var(--gold-bright);
  background: rgba(18, 163, 124, 0.09);
  border: 1px solid rgba(18, 163, 124, 0.2);
  font-size: 0.6rem;
}

.q-work {
  color: var(--muted);
  font-size: 0.62rem;
}

.q-diff {
  display: flex;
  gap: 2px;
}

.q-diff i {
  width: 9px;
  height: 2px;
  background: rgba(255, 255, 255, 0.12);
}

.q-diff i.lit {
  background: var(--gold);
}

.q-mode {
  margin-left: auto;
  color: var(--muted);
  font-size: 0.56rem;
  letter-spacing: 0.08em;
}

.q-text {
  margin: 1.4rem 0 1.8rem;
  font-family: var(--font-display);
  font-size: clamp(1.2rem, 2.2vw, 1.65rem);
  font-weight: 400;
  line-height: 1.8;
  letter-spacing: 0.04em;
  color: var(--paper);
}

.options {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
}

.option {
  position: relative;
  display: flex;
  align-items: center;
  gap: 0.85rem;
  width: 100%;
  padding: 0.9rem 1rem;
  border: 1px solid var(--border);
  border-radius: 11px;
  background: rgba(255, 255, 255, 0.018);
  text-align: left;
  color: var(--text-soft);
  transition: all 0.22s ease;
  overflow: hidden;
}

.option:not(:disabled):hover {
  border-color: rgba(18, 163, 124, 0.4);
  background: rgba(18, 163, 124, 0.055);
  transform: translateX(4px);
}

.option.selected {
  border-color: rgba(18, 163, 124, 0.55);
  background: rgba(18, 163, 124, 0.09);
}

.option.correct {
  border-color: rgba(105, 198, 164, 0.55);
  background: rgba(105, 198, 164, 0.09);
  color: #d8fbec;
}

.option.wrong {
  border-color: rgba(226, 107, 91, 0.55);
  background: rgba(226, 107, 91, 0.08);
  color: #ffd2ca;
  animation: shake 0.4s ease;
}

.option.dimmed {
  opacity: 0.55;
}

.option-key {
  flex: none;
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border-radius: 7px;
  border: 1px solid var(--border);
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.72rem;
  background: rgba(3, 7, 12, 0.4);
}

.option.correct .option-key {
  border-color: rgba(105, 198, 164, 0.4);
  color: var(--jade);
}

.option.wrong .option-key {
  border-color: rgba(226, 107, 91, 0.4);
  color: #ff9e8d;
}

.option-text {
  flex: 1;
  font-size: 0.84rem;
  line-height: 1.55;
}

.option-state {
  flex: none;
  color: var(--jade);
  font-size: 0.58rem;
  letter-spacing: 0.08em;
}

.option-state.wrong-mark {
  color: #ff9e8d;
}

.input-answer {
  margin-top: 0.4rem;
}

.answer-input-wrap {
  position: relative;
  display: flex;
  gap: 0.6rem;
}

.input-prefix {
  position: absolute;
  left: 0.85rem;
  top: 50%;
  transform: translateY(-50%);
  color: var(--gold-dim);
  font-family: var(--font-display);
  font-size: 0.72rem;
}

.answer-input-wrap input {
  flex: 1;
  padding: 0.9rem 1rem 0.9rem 2.4rem;
  font-size: 0.9rem;
  background: rgba(3, 7, 12, 0.4);
}

.input-hint {
  margin: 0.5rem 0 0;
  color: var(--muted);
  font-size: 0.6rem;
}

.waiting-answer {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  margin-top: 1rem;
  padding: 0.7rem 0.9rem;
  border: 1px dashed var(--border);
  border-radius: 9px;
  color: var(--text-soft);
  font-size: 0.66rem;
}

.waiting-answer .muted {
  margin-left: auto;
  font-size: 0.58rem;
}

.pulse-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--gold);
  animation: pulse-glow 1.1s infinite;
}

.reveal-block {
  animation: fade-in 0.3s ease;
}

.reveal-head {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  margin-bottom: 1rem;
}

.verdict {
  padding: 0.25rem 0.65rem;
  border-radius: 999px;
  font-size: 0.68rem;
  letter-spacing: 0.08em;
}

.verdict.good {
  color: var(--jade);
  background: rgba(105, 198, 164, 0.1);
  border: 1px solid rgba(105, 198, 164, 0.3);
}

.verdict.bad {
  color: #ff9e8d;
  background: rgba(226, 107, 91, 0.09);
  border: 1px solid rgba(226, 107, 91, 0.28);
}

.points {
  color: var(--gold-bright);
  font-family: var(--font-display);
  font-size: 0.9rem;
  animation: score-pop 0.45s ease;
}

.next-count {
  margin-left: auto;
  color: var(--muted);
  font-size: 0.6rem;
}

.reveal-options .option {
  cursor: default;
}

.input-reveal {
  display: flex;
  gap: 2rem;
  padding: 0.9rem 1rem;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: rgba(3, 7, 12, 0.3);
  flex-wrap: wrap;
}

.input-reveal div {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
}

.input-reveal small {
  color: var(--muted);
  font-size: 0.56rem;
}

.input-reveal strong {
  color: var(--jade);
  font-family: var(--font-display);
  font-size: 0.94rem;
  font-weight: 500;
}

.input-reveal span {
  font-size: 0.82rem;
}

.explanation {
  display: flex;
  gap: 0.65rem;
  margin-top: 1rem;
  padding: 0.8rem;
  border-radius: 9px;
  background: rgba(18, 163, 124, 0.04);
  border: 1px solid rgba(18, 163, 124, 0.1);
}

.exp-label {
  flex: none;
  width: 20px;
  height: 20px;
  display: grid;
  place-items: center;
  border-radius: 5px;
  color: var(--gold);
  background: rgba(18, 163, 124, 0.1);
  font-family: var(--font-display);
  font-size: 0.58rem;
}

.explanation p {
  margin: 0;
  color: var(--text-soft);
  font-size: 0.7rem;
  line-height: 1.7;
  white-space: pre-line;
}

.reveal-players {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-top: 1rem;
}

.reveal-player {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.38rem 0.45rem;
  border-radius: 7px;
  background: rgba(255, 255, 255, 0.015);
}

.reveal-player.correct {
  background: rgba(105, 198, 164, 0.035);
}

.rp-name {
  width: 72px;
  color: var(--text-soft);
  font-size: 0.64rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rp-answer {
  flex: 1;
  color: var(--muted);
  font-size: 0.6rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.reveal-player b {
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.72rem;
  font-weight: 500;
}

.play-side .chat-panel {
  height: 320px;
}

@media (max-width: 1150px) {
  .play-layout {
    grid-template-columns: 200px minmax(0, 1fr);
  }

  .play-side {
    grid-column: 1 / -1;
    display: grid;
    grid-template-columns: 280px minmax(0, 1fr);
    position: static;
  }

  .play-side .chat-panel {
    height: 280px;
  }
}

@media (max-width: 900px) {
  .waiting-layout {
    grid-template-columns: 1fr;
  }

  .waiting-side {
    position: static;
    display: grid;
    grid-template-columns: 280px minmax(0, 1fr);
  }

  .waiting-side .chat-panel {
    height: 300px;
  }

  .player-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .waiting-info-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 760px) {
  .play-layout {
    grid-template-columns: 1fr;
  }

  .score-side {
    position: static;
    order: 2;
  }

  .question-stage {
    order: 1;
  }

  .play-side {
    order: 3;
    grid-template-columns: 1fr;
  }

  .score-list {
    flex-direction: row;
    overflow-x: auto;
  }

  .score-row {
    flex: 0 0 160px;
  }

  .score-foot {
    display: none;
  }

  .question-card {
    min-height: 0;
  }
}

@media (max-width: 620px) {
  .room-title-line h1 {
    font-size: 1.18rem;
  }

  .room-subline {
    font-size: 0.58rem;
  }

  .room-actions .leave-btn {
    display: none;
  }

  .waiting-head {
    flex-direction: column;
  }

  .waiting-actions {
    width: 100%;
    justify-content: flex-start;
  }

  .waiting-main {
    padding: 1rem;
  }

  .player-grid {
    grid-template-columns: 1fr 1fr;
    gap: 0.5rem;
  }

  .seat-card {
    padding: 0.85rem 0.5rem;
  }

  .waiting-side {
    grid-template-columns: 1fr;
  }

  .options .option {
    padding: 0.75rem;
  }

  .option-text {
    font-size: 0.78rem;
  }

  .q-text {
    font-size: 1.12rem;
    line-height: 1.7;
  }

  .answer-input-wrap {
    flex-direction: column;
  }

  .answer-input-wrap .btn {
    width: 100%;
  }

  .input-reveal {
    gap: 1rem;
  }

  .reveal-player .rp-answer {
    display: none;
  }
}
</style>
