<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '@/lib/api'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import { sfx } from '@/lib/sfx'
import type { FaceAnswerResult, FaceState, Work } from '@/types'
import PlayerAvatar from '@/components/PlayerAvatar.vue'

type Phase = 'setup' | 'playing' | 'result'
const STORAGE_KEY = 'wenmo.face.match'

const router = useRouter()
const auth = useAuthStore()
const ui = useUIStore()
const works = ref<Work[]>([])
const qtypes = ref<string[]>([])
const phase = ref<Phase>('setup')
const starting = ref(false)
const loading = ref(false)
const showPassword = ref(false)
const state = ref<FaceState | null>(null)
const guestToken = ref('')
const result = ref<FaceAnswerResult | null>(null)
const selected = ref<number | null>(null)
const answerText = ref('')
const inputEl = ref<HTMLInputElement | null>(null)

const form = reactive({
  username: '',
  password: '',
  rounds: 6,
  workId: 0,
  qtype: '',
  difficulty: [] as number[],
})
const roundOptions = [4, 6, 8, 10]
const difficultyOptions = [
  { value: 1, label: '简单' },
  { value: 2, label: '中等' },
  { value: 3, label: '困难' },
]

const question = computed(() => state.value?.question || null)
const currentPlayer = computed(() =>
  state.value?.players.find((p) => p.role === state.value?.currentRole),
)
const nextPlayer = computed(() => {
  if (!result.value || !state.value) return null
  return state.value.players.find((p) => p.userId === result.value?.nextUserId) || null
})
const canAnswer = computed(() => phase.value === 'playing' && !result.value && !loading.value)
const progress = computed(() =>
  state.value ? Math.min(100, ((state.value.index - 1) / state.value.total) * 100) : 0,
)
const handoffText = computed(() => {
  if (!result.value) return ''
  if (state.value?.index === state.value?.total) return '最后一题答完啦，看看结果'
  return nextPlayer.value ? `把设备交给 ${nextPlayer.value.nickname}，继续下一题` : '继续下一题'
})
const winner = computed(() => {
  if (!state.value?.standings) return null
  const sorted = [...state.value.standings].sort((a, b) => (a.rank || 9) - (b.rank || 9))
  if (sorted.length === 2 && sorted[0]?.rank === 1 && sorted[1]?.rank === 1) return null
  return sorted[0]
})
const isDraw = computed(() =>
  Boolean(state.value?.standings && state.value.standings.every((p) => p.rank === 1)),
)

function toggleDifficulty(value: number) {
  const at = form.difficulty.indexOf(value)
  if (at >= 0) form.difficulty.splice(at, 1)
  else form.difficulty.push(value)
}

async function startMatch() {
  if (starting.value) return
  if (!form.username.trim() || !form.password) {
    ui.warning('请填写对手的账号和密码')
    return
  }
  if (form.username.trim().toLowerCase() === auth.user?.username.toLowerCase()) {
    ui.warning('不能和自己 PK 哦')
    return
  }
  starting.value = true
  try {
    sfx.start()
    const data = await api.startFaceToFace({
      opponentUsername: form.username.trim(),
      opponentPassword: form.password,
      rounds: form.rounds,
      workIds: form.workId ? [form.workId] : [],
      qtypes: form.qtype ? [form.qtype] : [],
      difficulty: form.difficulty,
    })
    guestToken.value = data.guestToken || ''
    state.value = data
    phase.value = data.finished ? 'result' : 'playing'
    result.value = null
    selected.value = null
    answerText.value = ''
    form.password = ''
    sessionStorage.setItem(
      STORAGE_KEY,
      JSON.stringify({ matchId: data.matchId, guestToken: guestToken.value }),
    )
    await nextTick()
    inputEl.value?.focus()
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '创建比赛失败')
  } finally {
    starting.value = false
  }
}

async function submitAnswer() {
  if (!question.value || !state.value || !canAnswer.value) return
  if (question.value.mode === 'choice' && selected.value === null) {
    ui.warning('先选一个答案吧')
    return
  }
  if (question.value.mode === 'input' && !answerText.value.trim()) {
    ui.warning('先写下答案吧')
    return
  }
  loading.value = true
  try {
    const data = await api.answerFaceToFace(state.value.matchId, {
      guestToken: state.value.currentRole === 'guest' ? guestToken.value : '',
      questionId: question.value.id,
      index: question.value.mode === 'choice' ? selected.value : null,
      text: question.value.mode === 'input' ? answerText.value.trim() : '',
    })
    result.value = data
    if (state.value) {
      state.value.hostScore = data.scores.host
      state.value.guestScore = data.scores.guest
      const p = state.value.players.find((item) => item.role === 'host')
      const g = state.value.players.find((item) => item.role === 'guest')
      if (p) p.score = data.scores.host
      if (g) g.score = data.scores.guest
    }
    if (data.correct) sfx.correct()
    else sfx.wrong()
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '提交失败')
  } finally {
    loading.value = false
  }
}

async function advance() {
  if (!state.value || !result.value) return
  loading.value = true
  try {
    const data = await api.nextFaceToFace(state.value.matchId)
    state.value = data
    result.value = null
    selected.value = null
    answerText.value = ''
    if (data.finished) {
      phase.value = 'result'
      sessionStorage.removeItem(STORAGE_KEY)
      sfx.win()
    } else {
      phase.value = 'playing'
      await nextTick()
      inputEl.value?.focus()
    }
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '继续失败')
  } finally {
    loading.value = false
  }
}

function reset() {
  phase.value = 'setup'
  state.value = null
  result.value = null
  guestToken.value = ''
  selected.value = null
  answerText.value = ''
  form.password = ''
  sessionStorage.removeItem(STORAGE_KEY)
}

function onKeydown(event: KeyboardEvent) {
  if (event.target instanceof HTMLInputElement || event.target instanceof HTMLTextAreaElement)
    return
  if (phase.value !== 'playing' || result.value) return
  if (question.value?.mode !== 'choice') return
  const idx = ['A', 'B', 'C', 'D'].indexOf(event.key.toUpperCase())
  if (idx >= 0) {
    selected.value = idx
    sfx.click()
  }
  if (event.key === 'Enter') void submitAnswer()
}

function formatPlayerRole(role: string) {
  return role === 'host' ? '房主' : '对手'
}

async function restoreSession() {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY)
    if (!raw) return
    const saved = JSON.parse(raw) as { matchId: string; guestToken: string }
    if (!saved.matchId) return
    const data = await api.getFaceToFace(saved.matchId)
    guestToken.value = saved.guestToken || ''
    state.value = data
    phase.value = data.finished ? 'result' : 'playing'
    if (data.answered && data.lastAnswer) {
      result.value = {
        correct: data.lastAnswer.correct,
        correctIndex: data.lastAnswer.correctIndex,
        correctText: data.lastAnswer.correctText,
        selectedText: data.lastAnswer.selectedText,
        points: data.lastAnswer.points,
        explanation: data.lastAnswer.explanation,
        nextUserId: data.nextUserId || 0,
        scores: { host: data.hostScore, guest: data.guestScore },
      }
    }
  } catch {
    sessionStorage.removeItem(STORAGE_KEY)
  }
}

onMounted(async () => {
  window.addEventListener('keydown', onKeydown)
  const [workData, typeData] = await Promise.all([
    api.works({ pageSize: 100 }).catch(() => ({ items: [] as Work[] })),
    api.questionTypes().catch(() => ({ items: [] as string[] })),
  ])
  works.value = workData.items
  qtypes.value = typeData.items
  await restoreSession()
})
onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))
</script>

<template>
  <div class="page face-page">
    <div class="container">
      <header class="face-head">
        <div>
          <span class="eyebrow">面对面 PK</span>
          <h1>两个人，一台设备，<span>轮流答题</span></h1>
          <p>各自登录自己的账号，答对得分，最后看谁更会语文。</p>
        </div>
        <div class="face-mode-note">不用等房间，面对面就能玩</div>
      </header>

      <section v-if="phase === 'setup'" class="face-setup panel">
        <div class="setup-cols">
          <div class="host-side">
            <span class="eyebrow">玩家 1</span>
            <div class="host-card">
              <PlayerAvatar
                :id="auth.user?.id"
                :nickname="auth.user?.nickname"
                :size="52"
                :ring="false"
              />
              <div>
                <strong>{{ auth.user?.nickname }}</strong>
                <small>@{{ auth.user?.username }} · 已登录</small>
              </div>
              <span class="ready-tag">就位</span>
            </div>
            <p class="host-hint">你现在是房主，把下面的账号交给坐在对面的朋友登录。</p>
          </div>

          <div class="divider-text"><span>VS</span></div>

          <div class="guest-side">
            <span class="eyebrow">玩家 2</span>
            <div class="field">
              <label for="opponent">对手账号</label>
              <input
                id="opponent"
                v-model="form.username"
                autocomplete="off"
                placeholder="输入对手的用户名"
              />
            </div>
            <div class="field">
              <label for="opponent-password">对手密码</label>
              <div class="password-wrap">
                <input
                  id="opponent-password"
                  v-model="form.password"
                  :type="showPassword ? 'text' : 'password'"
                  autocomplete="off"
                  placeholder="只用于本次身份验证"
                />
                <button type="button" @click="showPassword = !showPassword">
                  {{ showPassword ? '隐藏' : '显示' }}
                </button>
              </div>
              <span class="hint">密码不会保存在浏览器里。</span>
            </div>
          </div>
        </div>

        <div class="setup-options">
          <div class="field">
            <label>每人题数</label>
            <div class="segmented">
              <button
                v-for="n in roundOptions"
                :key="n"
                type="button"
                :class="{ active: form.rounds === n }"
                @click="form.rounds = n"
              >
                {{ n }}
              </button>
            </div>
            <span class="hint">共 {{ form.rounds * 2 }} 题，轮流作答</span>
          </div>
          <div class="field">
            <label>篇目范围</label>
            <select v-model.number="form.workId">
              <option :value="0">全部题库</option>
              <option v-for="work in works" :key="work.id" :value="work.id">
                {{ work.title }}
              </option>
            </select>
          </div>
          <div class="field">
            <label>题型</label>
            <select v-model="form.qtype">
              <option value="">不限题型</option>
              <option v-for="type in qtypes" :key="type" :value="type">{{ type }}</option>
            </select>
          </div>
          <div class="field">
            <label>难度</label>
            <div class="choice-chips">
              <button
                v-for="item in difficultyOptions"
                :key="item.value"
                type="button"
                :class="{ active: form.difficulty.includes(item.value) }"
                @click="toggleDifficulty(item.value)"
              >
                {{ item.label }}
              </button>
            </div>
          </div>
        </div>

        <div class="setup-foot">
          <p>每道题只由当前玩家作答，不能偷看对方题目。比赛结果会计入排行榜。</p>
          <button type="button" class="btn btn-lg" :disabled="starting" @click="startMatch">
            <span v-if="starting" class="spinner" />
            {{ starting ? '正在准备…' : '开始 PK' }}
          </button>
        </div>
      </section>

      <template v-else-if="phase === 'playing' && state && question">
        <div class="face-progress">
          <button type="button" class="back-text" @click="reset">← 结束这局</button>
          <div class="progress-line"><i :style="{ width: `${progress}%` }" /></div>
          <span>第 {{ state.index }} / {{ state.total }} 题</span>
        </div>

        <div class="face-board">
          <div
            v-for="p in state.players"
            :key="p.userId"
            class="face-player"
            :class="{ active: p.role === state.currentRole, winner: p.won }"
          >
            <PlayerAvatar
              :id="p.userId"
              :nickname="p.nickname"
              :avatar="p.avatar"
              :size="42"
              :ring="false"
            />
            <div>
              <strong>{{ p.nickname }}</strong>
              <small>{{ formatPlayerRole(p.role) }} · 答对 {{ p.correctCount }} 题</small>
            </div>
            <b>{{ p.score }}</b>
          </div>
        </div>

        <div v-if="!result" class="turn-banner">
          <span class="turn-dot" />
          轮到 <strong>{{ currentPlayer?.nickname }}</strong> 作答
          <span>其他玩家请先不要偷看～</span>
        </div>

        <div v-else class="turn-banner answered">
          <span class="turn-dot" />
          {{ result.correct ? '答对啦！' : '答错了' }} +{{ result.points }} 分
          <span>{{ handoffText }}</span>
        </div>

        <article class="face-card panel">
          <div class="p-meta">
            <span class="p-type">{{ question.qtype }}</span>
            <span class="p-work">{{ question.workTitle }}</span>
            <span class="p-mode">{{ question.mode === 'input' ? '输入题' : '选择题' }}</span>
          </div>
          <h2>{{ question.question }}</h2>

          <div v-if="!result" class="p-options">
            <template v-if="question.mode === 'choice'">
              <button
                v-for="(option, i) in question.options"
                :key="i"
                type="button"
                class="p-option"
                :class="{ selected: selected === i }"
                :disabled="!canAnswer"
                @click="selected = i"
              >
                <span>{{ String.fromCharCode(65 + i) }}</span>
                <b>{{ option }}</b>
              </button>
            </template>
            <form v-else class="p-input" @submit.prevent="submitAnswer">
              <input
                ref="inputEl"
                v-model="answerText"
                maxlength="120"
                placeholder="写下你的答案"
              />
              <button type="submit" class="btn" :disabled="!canAnswer">提交</button>
            </form>
            <button
              v-if="question.mode === 'choice'"
              type="button"
              class="btn p-submit"
              :disabled="loading || selected === null"
              @click="submitAnswer"
            >
              {{ loading ? '正在判分…' : '提交答案' }}
            </button>
          </div>

          <div v-else class="p-result">
            <div class="p-result-head">
              <span :class="['verdict', result.correct ? 'good' : 'bad']">{{
                result.correct ? '答对了' : '答错了'
              }}</span>
              <b>+{{ result.points }} 分</b>
              <span class="p-next-hint">{{ handoffText }}</span>
            </div>
            <div v-if="question.mode === 'choice'" class="p-options reveal">
              <div
                v-for="(option, i) in question.options"
                :key="i"
                class="p-option"
                :class="{
                  correct: i === result.correctIndex,
                  wrong: i === selected && i !== result.correctIndex,
                  dimmed: i !== result.correctIndex && i !== selected,
                }"
              >
                <span>{{ String.fromCharCode(65 + i) }}</span>
                <b>{{ option }}</b>
                <em v-if="i === result.correctIndex">正确答案</em>
                <em v-else-if="i === selected">你的选择</em>
              </div>
            </div>
            <div v-else class="p-answer-compare">
              <div>
                <small>参考答案</small><strong>{{ result.correctText }}</strong>
              </div>
              <div>
                <small>你的答案</small
                ><span :class="result.correct ? 'good-text' : 'bad-text'">{{
                  result.selectedText
                }}</span>
              </div>
            </div>
            <div class="p-explanation">
              <span>解析</span>
              <p>{{ result.explanation || '暂无解析，结合课本再理解一下。' }}</p>
            </div>
            <button type="button" class="btn p-next" @click="advance">
              {{ state.index >= state.total ? '看看结果' : handoffText }} →
            </button>
          </div>
        </article>
      </template>

      <section v-else-if="phase === 'result' && state" class="face-result panel">
        <span class="eyebrow">本局结果</span>
        <h2>{{ isDraw ? '平局，实力相当！' : `${winner?.nickname} 赢啦！` }}</h2>
        <p>面对面 PK · 共 {{ state.total }} 题，轮流作答</p>
        <div class="face-result-scores">
          <div v-for="p in state.standings" :key="p.userId" :class="{ won: p.rank === 1 }">
            <PlayerAvatar
              :id="p.userId"
              :nickname="p.nickname"
              :avatar="p.avatar"
              :size="50"
              :ring="false"
            />
            <strong>{{ p.nickname }}</strong>
            <b>{{ p.score }}<small> 分</small></b>
            <span>答对 {{ p.correctCount }} 题</span>
            <em v-if="p.rank === 1">第 1 名</em>
            <em v-else>第 2 名</em>
          </div>
        </div>
        <div class="result-actions">
          <button type="button" class="btn btn-ghost" @click="router.push('/')">回首页</button>
          <button type="button" class="btn" @click="reset">再来一局</button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.face-page {
  min-height: 100vh;
}

.face-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1rem;
  padding: 1.2rem 0 1.6rem;
}

.face-head h1 {
  margin: 0.45rem 0 0.5rem;
  font-size: clamp(1.9rem, 4vw, 2.9rem);
  font-weight: 800;
  letter-spacing: -0.02em;
}

.face-head h1 span {
  color: var(--gold);
}

.face-head p {
  margin: 0;
  color: var(--muted);
  font-size: 0.8rem;
}

.face-mode-note {
  color: var(--muted);
  font-size: 0.64rem;
  white-space: nowrap;
}

.face-setup {
  max-width: 880px;
  margin: 1rem auto 3rem;
  padding: clamp(1.3rem, 4vw, 2.2rem);
}

.setup-cols {
  display: grid;
  grid-template-columns: 1fr 46px 1fr;
  align-items: start;
  gap: 1rem;
}

.host-card {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  margin-top: 0.8rem;
  padding: 0.8rem;
  border-radius: 13px;
  background: #eefbf5;
  border: 1px solid rgba(18, 163, 124, 0.16);
}

.host-card > div {
  flex: 1;
  display: flex;
  flex-direction: column;
}

.host-card strong {
  font-size: 0.82rem;
}

.host-card small {
  margin-top: 0.15rem;
  color: var(--muted);
  font-size: 0.6rem;
}

.ready-tag {
  padding: 0.2rem 0.5rem;
  border-radius: 999px;
  background: #d9f6e9;
  color: #087f63;
  font-size: 0.56rem;
  font-weight: 700;
}

.host-hint {
  margin: 0.6rem 0 0;
  color: var(--muted);
  font-size: 0.64rem;
  line-height: 1.7;
}

.divider-text {
  display: grid;
  place-items: center;
  height: 100%;
  padding-top: 3rem;
}

.divider-text span {
  width: 36px;
  height: 36px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: #fff3e8;
  color: #d8753f;
  font-size: 0.64rem;
  font-weight: 800;
}

.password-wrap {
  position: relative;
  display: flex;
  align-items: center;
}

.password-wrap input {
  padding-right: 3.2rem;
}

.password-wrap button {
  position: absolute;
  right: 0.8rem;
  color: var(--muted);
  font-size: 0.6rem;
}

.setup-options {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 1rem;
  margin-top: 1.5rem;
  padding-top: 1.3rem;
  border-top: 1px solid var(--border);
}

.segmented {
  display: flex;
  gap: 3px;
  width: fit-content;
  padding: 3px;
  border: 1px solid var(--border);
  border-radius: 999px;
  background: #f4f9f6;
}

.segmented button {
  width: 30px;
  height: 27px;
  border-radius: 999px;
  color: var(--muted);
  font-size: 0.67rem;
}

.segmented button.active {
  color: #fff;
  background: linear-gradient(135deg, #20bd95, #0b9474);
  font-weight: 700;
}

.choice-chips {
  display: flex;
  gap: 0.35rem;
  flex-wrap: wrap;
}

.choice-chips button {
  padding: 0.45rem 0.68rem;
  border-radius: 8px;
  border: 1px solid var(--border);
  background: #fff;
  color: var(--muted);
  font-size: 0.64rem;
}

.choice-chips button.active {
  color: #087f63;
  border-color: rgba(18, 163, 124, 0.34);
  background: #eaf9f2;
  font-weight: 700;
}

.setup-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  margin-top: 1.6rem;
  padding-top: 1.1rem;
  border-top: 1px solid var(--border);
}

.setup-foot p {
  margin: 0;
  color: var(--muted);
  font-size: 0.64rem;
}

.face-progress {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  padding: 0 0.2rem 0.75rem;
  color: var(--muted);
  font-size: 0.64rem;
}

.back-text {
  color: var(--muted);
  font-size: 0.63rem;
  white-space: nowrap;
}

.progress-line {
  flex: 1;
  height: 3px;
  border-radius: 99px;
  background: #e4eee7;
  overflow: hidden;
}

.progress-line i {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #7fe1c3, #0f9d79);
  transition: width 0.3s;
}

.face-board {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0.7rem;
  margin-bottom: 0.75rem;
}

.face-player {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  padding: 0.65rem 0.75rem;
  border: 1px solid var(--border);
  border-radius: 13px;
  background: rgba(255, 255, 255, 0.7);
  transition: all 0.2s;
}

.face-player.active {
  border-color: rgba(18, 163, 124, 0.4);
  background: #eefbf5;
  box-shadow: 0 7px 20px rgba(35, 80, 55, 0.07);
}

.face-player > div {
  flex: 1;
  display: flex;
  flex-direction: column;
}

.face-player strong {
  font-size: 0.76rem;
}

.face-player small {
  margin-top: 0.12rem;
  color: var(--muted);
  font-size: 0.56rem;
}

.face-player > b {
  color: #0b9474;
  font-size: 1.05rem;
}

.turn-banner {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  margin-bottom: 0.75rem;
  color: var(--text-soft);
  font-size: 0.7rem;
}

.turn-banner strong {
  color: #0f9d79;
}

.turn-banner > span:last-child {
  margin-left: auto;
  color: var(--muted);
  font-size: 0.6rem;
}

.turn-banner.answered {
  color: #4d6d5b;
}

.turn-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #20bd95;
  box-shadow: 0 0 0 4px rgba(32, 189, 149, 0.12);
}

.face-card {
  padding: clamp(1.2rem, 3vw, 2rem);
}

.p-meta {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
}

.p-type {
  padding: 0.22rem 0.52rem;
  border-radius: 6px;
  background: #eaf9f2;
  color: #087f63;
  font-size: 0.58rem;
}

.p-work,
.p-mode {
  color: var(--muted);
  font-size: 0.6rem;
}

.p-mode {
  margin-left: auto;
}

.face-card h2 {
  margin: 1.2rem 0 1.5rem;
  font-size: clamp(1.1rem, 2.2vw, 1.5rem);
  line-height: 1.7;
  font-weight: 700;
}

.p-options {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.p-option {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  width: 100%;
  padding: 0.82rem 0.9rem;
  border: 1px solid rgba(26, 67, 47, 0.12);
  border-radius: 11px;
  background: #fbfdfb;
  text-align: left;
  color: var(--text-soft);
  transition: all 0.18s;
}

.p-option > span {
  flex: none;
  width: 26px;
  height: 26px;
  display: grid;
  place-items: center;
  border-radius: 7px;
  background: #f1f8f4;
  color: #0f9d79;
  font-weight: 800;
  font-size: 0.7rem;
}

.p-option > b {
  flex: 1;
  font-size: 0.8rem;
  font-weight: 500;
  line-height: 1.55;
}

.p-option:hover:not(.dimmed) {
  border-color: rgba(18, 163, 124, 0.35);
  background: #f4fcf7;
}

.p-option.selected {
  border-color: rgba(18, 163, 124, 0.5);
  background: #eaf9f2;
}

.p-option.correct {
  border-color: rgba(18, 163, 124, 0.5);
  background: #eafaf2;
}

.p-option.wrong {
  border-color: rgba(226, 107, 91, 0.45);
  background: #fff1ed;
  color: #9c3d2b;
}

.p-option.dimmed {
  opacity: 0.55;
}

.p-option em {
  font-style: normal;
  color: #0f9d79;
  font-size: 0.54rem;
}

.p-option.wrong em {
  color: #c84a31;
}

.p-input {
  display: flex;
  gap: 0.6rem;
}

.p-input input {
  flex: 1;
  background: #f8fbf9;
}

.p-submit {
  margin-top: 0.35rem;
  align-self: flex-end;
}

.p-result {
  animation: fade-in 0.22s ease;
}

.p-result-head {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  margin-bottom: 0.9rem;
}

.p-result-head b {
  color: #0f9d79;
  font-size: 0.85rem;
}

.p-next-hint {
  margin-left: auto;
  color: var(--muted);
  font-size: 0.58rem;
}

.verdict {
  padding: 0.25rem 0.6rem;
  border-radius: 999px;
  font-size: 0.66rem;
  font-weight: 700;
}

.verdict.good {
  color: #087f63;
  background: #eaf9f2;
}

.verdict.bad {
  color: #c84a31;
  background: #fff0ec;
}

.p-answer-compare {
  display: flex;
  gap: 2rem;
  padding: 0.85rem;
  border-radius: 9px;
  background: #f7fbf8;
  border: 1px solid var(--border);
}

.p-answer-compare div {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
}

.p-answer-compare small {
  color: var(--muted);
  font-size: 0.56rem;
}

.p-answer-compare strong {
  color: #0f9d79;
  font-size: 0.88rem;
}

.p-answer-compare span {
  font-size: 0.8rem;
}

.good-text {
  color: #0f9d79;
}

.bad-text {
  color: #c84a31;
}

.p-explanation {
  margin-top: 0.8rem;
  padding: 0.75rem;
  border-radius: 9px;
  background: #f7fbf8;
  border: 1px solid rgba(18, 163, 124, 0.1);
}

.p-explanation > span {
  display: inline-block;
  padding: 0.12rem 0.4rem;
  border-radius: 4px;
  background: #eaf9f2;
  color: #0f9d79;
  font-size: 0.54rem;
  font-weight: 700;
}

.p-explanation p {
  margin: 0.4rem 0 0;
  color: var(--text-soft);
  font-size: 0.7rem;
  line-height: 1.7;
}

.p-next {
  width: 100%;
  margin-top: 0.9rem;
}

.face-result {
  max-width: 580px;
  margin: 4rem auto;
  padding: 2rem;
  text-align: center;
}

.face-result h2 {
  margin: 0.55rem 0 0.35rem;
  font-size: 1.9rem;
}

.face-result > p {
  margin: 0;
  color: var(--muted);
  font-size: 0.7rem;
}

.face-result-scores {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0.8rem;
  margin-top: 1.5rem;
}

.face-result-scores > div {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.28rem;
  padding: 1rem 0.7rem;
  border-radius: 14px;
  border: 1px solid var(--border);
  background: #f9fcf9;
}

.face-result-scores > div.won {
  border-color: rgba(241, 184, 78, 0.35);
  background: #fff9e9;
}

.face-result-scores strong {
  font-size: 0.78rem;
}

.face-result-scores b {
  color: #0b9474;
  font-size: 1.4rem;
}

.face-result-scores b small {
  color: var(--muted);
  font-size: 0.58rem;
  font-weight: 400;
}

.face-result-scores span {
  color: var(--muted);
  font-size: 0.58rem;
}

.face-result-scores em {
  font-style: normal;
  color: #b47a13;
  font-size: 0.56rem;
}

.result-actions {
  display: flex;
  justify-content: center;
  gap: 0.6rem;
  margin-top: 1.3rem;
}

@media (max-width: 800px) {
  .face-head {
    align-items: flex-start;
    flex-direction: column;
  }

  .face-mode-note {
    display: none;
  }

  .setup-cols {
    grid-template-columns: 1fr;
  }

  .divider-text {
    padding: 0;
    height: auto;
  }

  .divider-text span {
    width: 100%;
    height: 26px;
    border-radius: 6px;
  }

  .setup-options {
    grid-template-columns: 1fr 1fr;
  }

  .setup-foot {
    align-items: flex-start;
    flex-direction: column;
  }

  .setup-foot .btn {
    width: 100%;
  }
}

@media (max-width: 560px) {
  .face-head h1 {
    font-size: 1.8rem;
  }

  .setup-options {
    grid-template-columns: 1fr;
  }

  .face-board {
    grid-template-columns: 1fr;
  }

  .turn-banner {
    flex-wrap: wrap;
  }

  .turn-banner > span:last-child {
    width: 100%;
    margin-left: 0.7rem;
  }

  .p-input {
    flex-direction: column;
  }

  .p-result-head {
    flex-wrap: wrap;
  }

  .p-next-hint {
    width: 100%;
    margin-left: 0;
  }

  .p-answer-compare {
    gap: 1rem;
    flex-direction: column;
  }

  .face-result-scores {
    grid-template-columns: 1fr;
  }
}
</style>
