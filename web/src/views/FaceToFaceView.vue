<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '@/lib/api'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import { sfx } from '@/lib/sfx'
import type { FaceReveal, FaceState, ModeQuestion, Subject, Work } from '@/types'
import PlayerAvatar from '@/components/PlayerAvatar.vue'
import BaseSelect from '@/components/BaseSelect.vue'
import SubjectChooser from '@/components/SubjectChooser.vue'

type Phase = 'setup' | 'playing' | 'result'
type Side = 'host' | 'guest'
const STORAGE_KEY = 'wenmo.face.match'

const router = useRouter()
const auth = useAuthStore()
const ui = useUIStore()
const works = ref<Work[]>([])
const qtypes = ref<string[]>([])
const subjects = ref<Subject[]>([])
const phase = ref<Phase>('setup')
const starting = ref(false)
const state = ref<FaceState | null>(null)
const guestToken = ref('')
const showRules = ref(false)

const hostResult = ref<FaceReveal | null>(null)
const guestResult = ref<FaceReveal | null>(null)
const hostRevealQuestion = ref<ModeQuestion | null>(null)
const guestRevealQuestion = ref<ModeQuestion | null>(null)
const hostSelected = ref<number | null>(null)
const guestSelected = ref<number | null>(null)
const hostText = ref('')
const guestText = ref('')
const hostLoading = ref(false)
const guestLoading = ref(false)
const hostNextLoading = ref(false)
const guestNextLoading = ref(false)

const accountMode = ref(false)
const showPassword = ref(false)
const form = reactive({
  opponentNickname: '玩家二',
  opponentUsername: '',
  opponentPassword: '',
  rounds: 6,
  subject: 'chinese',
  maxLevel: 0,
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
const workOptions = computed(() => [
  { value: 0, label: '全部题库' },
  ...works.value.map((work) => ({
    value: work.id,
    label: work.title,
    hint: [work.levelName, work.book].filter(Boolean).join(' · '),
  })),
])
const qtypeOptions = computed(() => [
  { value: '', label: '不限题型' },
  ...qtypes.value.map((type) => ({ value: type, label: type })),
])

const host = computed(() => state.value?.host)
const guest = computed(() => state.value?.guest)
const finished = computed(() => state.value?.status === 'finished')
const winner = computed(() => {
  if (!state.value?.standings) return null
  const sorted = [...state.value.standings].sort((a, b) => (a.rank || 9) - (b.rank || 9))
  if (sorted.length === 2 && sorted[0]?.rank === 1 && sorted[1]?.rank === 1) return null
  return sorted[0]
})
const isDraw = computed(() => Boolean(state.value?.standings?.every((p) => p.rank === 1)))

function toggleDifficulty(value: number) {
  const at = form.difficulty.indexOf(value)
  if (at >= 0) form.difficulty.splice(at, 1)
  else form.difficulty.push(value)
}

async function start() {
  if (starting.value) return
  if (accountMode.value) {
    if (!form.opponentUsername.trim() || !form.opponentPassword) {
      ui.warning('请填写玩家二的账号和密码')
      return
    }
  } else {
    const opponent = form.opponentNickname.trim()
    if (opponent.length < 2) {
      ui.warning('给玩家二取个名字吧')
      return
    }
  }
  starting.value = true
  try {
    sfx.start()
    const common = {
      rounds: form.rounds,
      subject: form.subject,
      maxLevel: form.maxLevel,
      workIds: form.workId ? [form.workId] : [],
      qtypes: form.qtype ? [form.qtype] : [],
      difficulty: form.difficulty,
    }
    const data = accountMode.value
      ? await api.startFaceToFace({
          ...common,
          opponentUsername: form.opponentUsername.trim(),
          opponentPassword: form.opponentPassword,
        })
      : await api.startFaceLocal({ ...common, opponentNickname: form.opponentNickname.trim() })
    guestToken.value = data.guestToken || ''
    state.value = data
    clearResults()
    phase.value = data.status === 'finished' ? 'result' : 'playing'
    sessionStorage.setItem(
      STORAGE_KEY,
      JSON.stringify({ matchId: data.matchId, guestToken: guestToken.value }),
    )
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '创建比赛失败')
  } finally {
    starting.value = false
  }
}

function sideOf(side: Side) {
  return side === 'host' ? host.value : guest.value
}

function selectedOf(side: Side) {
  return side === 'host' ? hostSelected : guestSelected
}

function textOf(side: Side) {
  return side === 'host' ? hostText : guestText
}

async function submit(side: Side) {
  const sideData = sideOf(side)
  const question = sideData?.question
  if (!question || !state.value || sideData.finished) return
  if (side === 'host' ? hostLoading.value : guestLoading.value) return
  const selected = selectedOf(side)
  const text = textOf(side)
  if (question.mode === 'choice' && selected.value === null) {
    ui.warning(`请选手${side === 'host' ? '玩家一' : '玩家二'}先选一个答案`)
    return
  }
  if (question.mode === 'input' && !text.value.trim()) {
    ui.warning(`请选手${side === 'host' ? '玩家一' : '玩家二'}先写下答案`)
    return
  }
  if (side === 'host') {
    hostLoading.value = true
    hostRevealQuestion.value = question
  } else {
    guestLoading.value = true
    guestRevealQuestion.value = question
  }
  try {
    const data = await api.answerFaceToFace(state.value.matchId, {
      guestToken: side === 'guest' ? guestToken.value : undefined,
      questionId: question.id,
      index: question.mode === 'choice' ? selected.value : null,
      text: question.mode === 'input' ? text.value.trim() : '',
    })
    state.value = data
    if (side === 'host') {
      hostResult.value = data.reveal
      hostSelected.value = null
      hostText.value = ''
    } else {
      guestResult.value = data.reveal
      guestSelected.value = null
      guestText.value = ''
    }
    if (data.reveal.correct) sfx.correct()
    else sfx.wrong()
    if (data.status === 'finished') sfx.win()
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '提交失败，请再试一次')
  } finally {
    if (side === 'host') hostLoading.value = false
    else guestLoading.value = false
  }
}

function clearSideResult(side: Side) {
  if (side === 'host') {
    hostResult.value = null
    hostRevealQuestion.value = null
  } else {
    guestResult.value = null
    guestRevealQuestion.value = null
  }
}

async function next(side: Side) {
  if (!state.value || finished.value) {
    if (finished.value) showFinal()
    return
  }
  if (side === 'host' ? hostNextLoading.value : guestNextLoading.value) return
  // 先答完的一侧已经没有下一题，只收起解析并展示“已全部答完”，
  // 不再请求 ready 接口，避免给空题重置计时。
  if (sideOf(side)?.finished || !sideOf(side)?.question) {
    clearSideResult(side)
    sfx.click()
    return
  }
  if (side === 'host') hostNextLoading.value = true
  else guestNextLoading.value = true
  try {
    const data = await api.readyFaceToFace(
      state.value.matchId,
      side === 'guest' ? guestToken.value : undefined,
    )
    state.value = data
    clearSideResult(side)
    sfx.click()
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '下一题加载失败')
  } finally {
    if (side === 'host') hostNextLoading.value = false
    else guestNextLoading.value = false
  }
}

function clearResults() {
  hostResult.value = null
  guestResult.value = null
  hostSelected.value = null
  guestSelected.value = null
  hostText.value = ''
  guestText.value = ''
  hostRevealQuestion.value = null
  guestRevealQuestion.value = null
  hostNextLoading.value = false
  guestNextLoading.value = false
}

function showFinal() {
  if (!finished.value) return
  phase.value = 'result'
  sessionStorage.removeItem(STORAGE_KEY)
  void auth.refresh()
}

function reset() {
  phase.value = 'setup'
  state.value = null
  guestToken.value = ''
  clearResults()
  sessionStorage.removeItem(STORAGE_KEY)
}

function choose(side: Side, index: number) {
  if (side === 'host') hostSelected.value = index
  else guestSelected.value = index
  sfx.click()
}

async function restore() {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY)
    if (!raw) return
    const saved = JSON.parse(raw) as { matchId: string; guestToken?: string }
    if (!saved.matchId) return
    const data = await api.getFaceToFace(saved.matchId)
    guestToken.value = saved.guestToken || ''
    state.value = data
    phase.value = data.status === 'finished' ? 'result' : 'playing'
  } catch {
    sessionStorage.removeItem(STORAGE_KEY)
  }
}

async function loadFilterData() {
  const [workData, typeData] = await Promise.all([
    api
      .works({ pageSize: 100, subject: form.subject, maxLevel: form.maxLevel })
      .catch(() => ({ items: [] as Work[] })),
    api.questionTypes(form.subject).catch(() => ({ items: [] as string[] })),
  ])
  works.value = workData.items
  qtypes.value = typeData.items
}

watch(
  () => [form.subject, form.maxLevel],
  () => {
    form.workId = 0
    form.qtype = ''
    form.difficulty = []
    void loadFilterData()
  },
)

onMounted(async () => {
  try {
    const data = await api.subjects()
    subjects.value = data.items
  } catch {
    /* 使用默认语文科目 */
  }
  await loadFilterData()
  await restore()
})
</script>

<template>
  <div class="face-page">
    <header class="face-topbar">
      <RouterLink to="/" class="face-brand">
        <span class="brand-mark">语</span>
        <span>面对面 PK</span>
      </RouterLink>
      <div v-if="phase === 'playing' && state" class="top-score">
        <span class="top-player host">{{ host?.nickname }}</span>
        <b>{{ host?.score || 0 }}</b>
        <i>:</i>
        <b>{{ guest?.score || 0 }}</b>
        <span class="top-player guest">{{ guest?.nickname }}</span>
      </div>
      <div class="top-actions">
        <span v-if="auth.isGuest" class="top-guest">访客模式 · 不保存</span>
        <RouterLink v-if="auth.isGuest" to="/login" class="top-login">登录</RouterLink>
        <button v-if="phase !== 'setup'" type="button" class="top-exit" @click="reset">
          结束本局
        </button>
      </div>
    </header>

    <main class="face-main">
      <section v-if="phase === 'setup'" class="setup-screen">
        <div class="setup-intro">
          <span class="setup-kicker">课堂对战</span>
          <h1>面对面 PK</h1>
          <p>一块大屏，两位玩家，左右同时答题。不用登录，坐下就能玩。</p>
        </div>

        <div v-if="auth.isMember" class="account-switch">
          <button type="button" :class="{ active: !accountMode }" @click="accountMode = false">
            访客对战
          </button>
          <button type="button" :class="{ active: accountMode }" @click="accountMode = true">
            账号对战
          </button>
          <span>{{ accountMode ? '双方账号都计入排行榜' : '无需登录，不保存战绩' }}</span>
        </div>

        <div class="setup-grid">
          <div class="player-setup host-setup">
            <span class="setup-label">玩家一</span>
            <div class="setup-player-row">
              <PlayerAvatar
                :id="auth.user?.id"
                :nickname="auth.user?.nickname"
                :size="54"
                :ring="false"
              />
              <div>
                <strong>{{ auth.user?.nickname || '玩家一' }}</strong>
                <small>当前设备账号</small>
              </div>
            </div>
          </div>

          <div class="vs-badge">VS</div>

          <div class="player-setup guest-setup">
            <span class="setup-label">玩家二</span>
            <template v-if="!accountMode">
              <div class="setup-player-row">
                <div class="guest-avatar">二</div>
                <div class="guest-name-field">
                  <input
                    v-model="form.opponentNickname"
                    maxlength="24"
                    placeholder="玩家二的名字"
                    aria-label="玩家二名字"
                  />
                  <small>无需登录，直接加入</small>
                </div>
              </div>
            </template>
            <template v-else>
              <div class="account-fields">
                <input
                  v-model="form.opponentUsername"
                  autocomplete="off"
                  placeholder="对手用户名"
                />
                <div class="account-password">
                  <input
                    v-model="form.opponentPassword"
                    :type="showPassword ? 'text' : 'password'"
                    autocomplete="off"
                    placeholder="对手密码"
                  />
                  <button type="button" @click="showPassword = !showPassword">
                    {{ showPassword ? '隐藏' : '显示' }}
                  </button>
                </div>
              </div>
            </template>
          </div>
        </div>

        <div class="subject-block">
          <SubjectChooser
            v-model:subject="form.subject"
            v-model:max-level="form.maxLevel"
            :subjects="subjects"
          />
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
          </div>
          <div class="field">
            <label>篇目</label>
            <BaseSelect
              v-model="form.workId"
              :options="workOptions"
              placeholder="全部题库"
              aria-label="选择篇目"
            />
          </div>
          <div class="field">
            <label>题型</label>
            <BaseSelect
              v-model="form.qtype"
              :options="qtypeOptions"
              placeholder="不限题型"
              aria-label="选择题型"
            />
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

        <button type="button" class="start-duel" :disabled="starting" @click="start">
          <span v-if="starting" class="spinner" />
          {{ starting ? '正在发牌…' : '开始 PK' }}
          <i>→</i>
        </button>

        <button type="button" class="rules-toggle" @click="showRules = !showRules">
          {{ showRules ? '收起规则' : '怎么玩？' }}
        </button>
        <div v-if="showRules" class="rules-card">
          两位玩家各自拿到一组题目，在同一块屏幕上同时作答。答对得分，答错不扣分，全部答完后按总分决出胜负。
          面对面模式不计入排行榜。
        </div>
      </section>

      <section v-else-if="phase === 'playing' && state" class="duel-screen">
        <div class="duel-grid">
          <!-- 玩家一 -->
          <section class="duel-side side-host" :class="{ done: host?.finished && !hostResult }">
            <header class="side-head">
              <div class="side-id">
                <PlayerAvatar
                  :id="host?.userId"
                  :nickname="host?.nickname"
                  :avatar="host?.avatar"
                  :size="44"
                  :ring="false"
                />
                <div>
                  <span class="side-role">玩家一</span>
                  <strong>{{ host?.nickname }}</strong>
                </div>
              </div>
              <div class="side-score">
                <b>{{ host?.score || 0 }}</b><small>分</small>
              </div>
            </header>
            <div class="side-progress">
              <i
                :style="{
                  width: `${((host?.answeredCount || 0) / Math.max(1, host?.total || 1)) * 100}%`,
                }"
              />
            </div>

            <div v-if="hostResult && !finished" class="side-reveal">
              <span
                class="reveal-verdict"
                :class="{ good: hostResult.correct, bad: !hostResult.correct }"
              >
                {{ hostResult.correct ? '答对啦！' : '答错了' }}
              </span>
              <strong v-if="hostResult.correct" class="reveal-points"
                >+{{ hostResult.points }} 分</strong
              >
              <div v-if="hostRevealQuestion?.mode === 'choice'" class="reveal-options">
                <div
                  v-for="(option, i) in hostRevealQuestion.options"
                  :key="i"
                  class="reveal-option"
                  :class="{
                    correct: i === hostResult.correctIndex,
                    dimmed: i !== hostResult.correctIndex,
                  }"
                >
                  <span>{{ String.fromCharCode(65 + i) }}</span>{{ option }}
                </div>
              </div>
              <div v-else class="reveal-answer">
                正确答案：<b>{{ hostResult.correctText }}</b>
              </div>
              <div class="reveal-explain">
                <span>解析</span>
                <p>{{ hostResult.explanation || '结合课本再理解一下。' }}</p>
              </div>
              <button
                type="button"
                class="side-next"
                :disabled="hostNextLoading"
                @click="next('host')"
              >
                {{ hostNextLoading ? '加载中…' : host?.finished ? '已答完，等待对手' : '下一题 →' }}
              </button>
            </div>

            <template v-else-if="host?.question">
              <div class="side-question-body">
                <div class="q-meta">
                  <span>{{ host.question.qtype }}</span>
                  <span>{{ host.question.workTitle }}</span>
                  <span class="q-mode">{{
                    host.question.mode === 'input' ? '输入题' : '选择题'
                  }}</span>
                </div>
                <h2 class="q-title">{{ host.question.question }}</h2>
                <div v-if="host.question.mode === 'choice'" class="options">
                  <button
                    v-for="(option, i) in host.question.options"
                    :key="i"
                    type="button"
                    class="option"
                    :class="{ selected: hostSelected === i }"
                    @click="choose('host', i)"
                  >
                    <span>{{ String.fromCharCode(65 + i) }}</span><b>{{ option }}</b>
                  </button>
                </div>
                <form v-else class="input-answer" @submit.prevent="submit('host')">
                  <input v-model="hostText" maxlength="120" placeholder="写下答案" />
                  <button type="submit" :disabled="hostLoading">提交</button>
                </form>
                <button
                  v-if="host.question.mode === 'choice'"
                  type="button"
                  class="submit-answer"
                  :disabled="hostLoading || hostSelected === null"
                  @click="submit('host')"
                >
                  {{ hostLoading ? '判分中…' : '提交答案' }}
                </button>
              </div>
              <p class="side-hint">玩家一作答区 · 答对自动加分</p>
            </template>

            <div v-else class="side-complete">
              <span class="complete-mark">✓</span>
              <strong>{{ host?.nickname }} 已全部答完</strong>
              <p>{{ finished ? '双方都完成了，看看结果吧' : '等玩家二完成后一起结算' }}</p>
              <button v-if="finished" type="button" class="side-next" @click="showFinal">
                查看结果 →
              </button>
            </div>
          </section>

          <!-- 玩家二 -->
          <section class="duel-side side-guest" :class="{ done: guest?.finished && !guestResult }">
            <header class="side-head">
              <div class="side-id">
                <PlayerAvatar
                  :id="guest?.userId"
                  :nickname="guest?.nickname"
                  :avatar="guest?.avatar"
                  :size="44"
                  :ring="false"
                />
                <div>
                  <span class="side-role guest">玩家二</span>
                  <strong>{{ guest?.nickname }}</strong>
                </div>
              </div>
              <div class="side-score">
                <b>{{ guest?.score || 0 }}</b><small>分</small>
              </div>
            </header>
            <div class="side-progress guest">
              <i
                :style="{
                  width: `${((guest?.answeredCount || 0) / Math.max(1, guest?.total || 1)) * 100}%`,
                }"
              />
            </div>

            <div v-if="guestResult && !finished" class="side-reveal">
              <span
                class="reveal-verdict"
                :class="{ good: guestResult.correct, bad: !guestResult.correct }"
              >
                {{ guestResult.correct ? '答对啦！' : '答错了' }}
              </span>
              <strong v-if="guestResult.correct" class="reveal-points guest"
                >+{{ guestResult.points }} 分</strong
              >
              <div v-if="guestRevealQuestion?.mode === 'choice'" class="reveal-options">
                <div
                  v-for="(option, i) in guestRevealQuestion.options"
                  :key="i"
                  class="reveal-option"
                  :class="{
                    correct: i === guestResult.correctIndex,
                    dimmed: i !== guestResult.correctIndex,
                  }"
                >
                  <span>{{ String.fromCharCode(65 + i) }}</span>{{ option }}
                </div>
              </div>
              <div v-else class="reveal-answer">
                正确答案：<b>{{ guestResult.correctText }}</b>
              </div>
              <div class="reveal-explain">
                <span>解析</span>
                <p>{{ guestResult.explanation || '结合课本再理解一下。' }}</p>
              </div>
              <button
                type="button"
                class="side-next guest"
                :disabled="guestNextLoading"
                @click="next('guest')"
              >
                {{
                  guestNextLoading ? '加载中…' : guest?.finished ? '已答完，等待对手' : '下一题 →'
                }}
              </button>
            </div>

            <template v-else-if="guest?.question">
              <div class="side-question-body">
                <div class="q-meta">
                  <span>{{ guest.question.qtype }}</span>
                  <span>{{ guest.question.workTitle }}</span>
                  <span class="q-mode">{{
                    guest.question.mode === 'input' ? '输入题' : '选择题'
                  }}</span>
                </div>
                <h2 class="q-title">{{ guest.question.question }}</h2>
                <div v-if="guest.question.mode === 'choice'" class="options">
                  <button
                    v-for="(option, i) in guest.question.options"
                    :key="i"
                    type="button"
                    class="option guest"
                    :class="{ selected: guestSelected === i }"
                    @click="choose('guest', i)"
                  >
                    <span>{{ String.fromCharCode(65 + i) }}</span><b>{{ option }}</b>
                  </button>
                </div>
                <form v-else class="input-answer guest" @submit.prevent="submit('guest')">
                  <input v-model="guestText" maxlength="120" placeholder="写下答案" />
                  <button type="submit" :disabled="guestLoading">提交</button>
                </form>
                <button
                  v-if="guest.question.mode === 'choice'"
                  type="button"
                  class="submit-answer guest"
                  :disabled="guestLoading || guestSelected === null"
                  @click="submit('guest')"
                >
                  {{ guestLoading ? '判分中…' : '提交答案' }}
                </button>
              </div>
              <p class="side-hint guest">玩家二作答区 · 同时答题</p>
            </template>

            <div v-else class="side-complete">
              <span class="complete-mark guest">✓</span>
              <strong>{{ guest?.nickname }} 已全部答完</strong>
              <p>{{ finished ? '双方都完成了，看看结果吧' : '等玩家一完成后一起结算' }}</p>
              <button v-if="finished" type="button" class="side-next guest" @click="showFinal">
                查看结果 →
              </button>
            </div>
          </section>
        </div>

        <div v-if="finished" class="finish-bar">
          <span>双方都答完啦</span>
          <button type="button" @click="showFinal">查看最终结果 →</button>
        </div>
      </section>

      <section v-else-if="phase === 'result' && state" class="result-screen">
        <span class="result-kicker">本局结果</span>
        <h1>{{ isDraw ? '势均力敌，平局！' : `${winner?.nickname} 赢啦！` }}</h1>
        <p>本局 {{ state.total }} 题 · 左右同时答题</p>
        <div class="result-duel">
          <div v-for="p in state.standings" :key="p.userId" :class="{ winner: p.rank === 1 }">
            <PlayerAvatar
              :id="p.userId"
              :nickname="p.nickname"
              :avatar="p.avatar"
              :size="64"
              :ring="false"
            />
            <span class="result-role">{{ p.role === 'host' ? '玩家一' : '玩家二' }}</span>
            <RouterLink v-if="!p.isGuest" :to="`/users/${p.userId}`" class="result-name">{{
              p.nickname
            }}</RouterLink>
            <strong v-else>{{ p.nickname }}</strong>
            <b>{{ p.score }}<small> 分</small></b>
            <em>答对 {{ p.correctCount }} 题</em>
            <i v-if="p.rank === 1">胜</i>
          </div>
        </div>
        <div class="result-actions">
          <button type="button" class="btn btn-ghost" @click="router.push('/')">回首页</button>
          <button type="button" class="btn" @click="reset">再来一局</button>
        </div>
      </section>
    </main>
  </div>
</template>

<style scoped>
.face-page {
  min-height: 100vh;
  /* 保留渐变色氛围，但只使用静态渐变，避免大屏上的动态模糊合成。 */
  background:
    radial-gradient(1100px 560px at 6% -4%, rgba(32, 189, 149, 0.13), transparent 66%),
    radial-gradient(1000px 560px at 96% 102%, rgba(255, 158, 110, 0.12), transparent 66%),
    linear-gradient(180deg, #f9fdfb 0%, #f4faf6 100%);
}

.face-topbar {
  height: 62px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  padding: 0 clamp(1rem, 3vw, 2.4rem);
  border-bottom: 1px solid rgba(26, 67, 47, 0.09);
  background: #ffffff;
}

.face-brand {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  color: #1f3d31;
  font-size: 0.84rem;
  font-weight: 800;
}

.brand-mark {
  width: 31px;
  height: 31px;
  display: grid;
  place-items: center;
  border-radius: 9px;
  color: #fff;
  background: linear-gradient(135deg, #20bd95, #0b9474);
  font-size: 0.78rem;
}

.top-score {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  font-size: 0.7rem;
  color: #71857a;
}

.top-score b {
  font-size: 1.25rem;
  color: #0b9474;
}

.top-score i {
  font-style: normal;
  color: #b7c6bd;
}

.top-player {
  max-width: 150px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.top-player.guest {
  color: #b06a43;
}

.top-actions {
  display: flex;
  align-items: center;
  gap: 0.55rem;
}

.top-guest {
  color: #a3895c;
  font-size: 0.6rem;
}

.top-login,
.top-exit {
  color: #0f9d79;
  font-size: 0.64rem;
  font-weight: 700;
}

.top-exit {
  color: #728078;
}

.face-main {
  min-height: calc(100vh - 62px);
}

.setup-screen {
  max-width: 1000px;
  margin: 0 auto;
  padding: clamp(2rem, 6vh, 4.5rem) clamp(1.1rem, 4vw, 2rem) 3rem;
}

.setup-intro {
  text-align: center;
  margin-bottom: 2rem;
}

.setup-kicker,
.result-kicker {
  color: #8da79b;
  font-size: 0.55rem;
  font-weight: 800;
  letter-spacing: 0.18em;
}

.setup-intro h1 {
  margin: 0.6rem 0 0.5rem;
  font-size: clamp(2.3rem, 5vw, 4rem);
  letter-spacing: -0.04em;
  color: #173b2e;
}

.setup-intro p {
  margin: 0;
  color: #7f9589;
  font-size: 0.82rem;
}

.account-switch {
  display: flex;
  align-items: center;
  gap: 0.25rem;
  width: fit-content;
  margin: 0 auto 1rem;
  padding: 3px;
  border-radius: 999px;
  border: 1px solid rgba(26, 67, 47, 0.1);
  background: #fff;
}

.account-switch button {
  padding: 0.38rem 0.7rem;
  border-radius: 999px;
  color: #8a9e92;
  font-size: 0.62rem;
}

.account-switch button.active {
  background: #173b2e;
  color: #fff;
  font-weight: 700;
}

.account-switch span {
  padding: 0 0.45rem;
  color: #a3b3a9;
  font-size: 0.56rem;
}

.account-fields {
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
  margin-top: 0.4rem;
}

.account-fields input {
  width: 100%;
  padding: 0.5rem 0.7rem;
  border: 1px solid rgba(196, 120, 72, 0.2);
  border-radius: 8px;
  background: #fff;
  color: #6d4a33;
  font-size: 0.72rem;
}

.account-password {
  position: relative;
}

.account-password input {
  padding-right: 3rem;
}

.account-password button {
  position: absolute;
  right: 0.6rem;
  top: 50%;
  transform: translateY(-50%);
  color: #b08a70;
  font-size: 0.56rem;
}

.subject-block {
  margin: 1rem 0 1.2rem;
  padding: 0.8rem;
  border: 1px solid rgba(26, 67, 47, 0.1);
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.7);
}

.setup-grid {
  display: grid;
  grid-template-columns: 1fr 54px 1fr;
  align-items: center;
  gap: 1rem;
}

.player-setup {
  padding: 1.1rem;
  border: 1px solid rgba(26, 67, 47, 0.1);
  border-radius: 18px;
  background: #fff;
  box-shadow: 0 6px 18px rgba(42, 78, 59, 0.04);
}

.guest-setup {
  background: #fffaf5;
  border-color: rgba(218, 142, 93, 0.18);
}

.setup-label {
  display: block;
  color: #9aada2;
  font-size: 0.56rem;
  font-weight: 700;
  margin-bottom: 0.7rem;
}

.setup-player-row {
  display: flex;
  align-items: center;
  gap: 0.75rem;
}

.setup-player-row > div:not(.guest-avatar) {
  display: flex;
  flex-direction: column;
  gap: 0.15rem;
}

.setup-player-row strong {
  font-size: 0.95rem;
  color: #24483a;
}

.setup-player-row small {
  color: #9aada2;
  font-size: 0.6rem;
}

.guest-avatar {
  width: 54px;
  height: 54px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: 15px;
  background: #ffeedf;
  color: #c37645;
  font-size: 1rem;
  font-weight: 800;
}

.guest-name-field {
  flex: 1;
}

.guest-name-field input {
  width: 100%;
  padding: 0.45rem 0;
  border: 0;
  border-bottom: 1px solid rgba(196, 120, 72, 0.25);
  background: transparent;
  color: #6d4a33;
  font-size: 0.95rem;
  font-weight: 700;
}

.vs-badge {
  width: 44px;
  height: 44px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: #173b2e;
  color: #fff;
  font-size: 0.62rem;
  font-weight: 800;
}

.setup-options {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 1rem;
  margin-top: 1.4rem;
  padding: 1.2rem;
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.7);
  border: 1px solid rgba(26, 67, 47, 0.09);
}

.segmented {
  display: flex;
  gap: 3px;
  width: fit-content;
  padding: 3px;
  border: 1px solid rgba(26, 67, 47, 0.1);
  border-radius: 999px;
  background: #f2f8f4;
}

.segmented button {
  width: 30px;
  height: 27px;
  border-radius: 999px;
  color: #82978c;
  font-size: 0.68rem;
}

.segmented button.active {
  color: #fff;
  background: #0f9d79;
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
  border: 1px solid rgba(26, 67, 47, 0.1);
  background: #fff;
  color: #82978c;
  font-size: 0.64rem;
}

.choice-chips button.active {
  color: #087f63;
  border-color: rgba(18, 163, 124, 0.32);
  background: #eaf9f2;
  font-weight: 700;
}

.start-duel {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.55rem;
  width: min(360px, 100%);
  margin: 1.6rem auto 0;
  padding: 0.95rem 1.2rem;
  border-radius: 13px;
  background: linear-gradient(135deg, #20bd95, #0b9474);
  color: #fff;
  font-size: 0.92rem;
  font-weight: 800;
  box-shadow: 0 8px 18px rgba(15, 157, 121, 0.18);
}

.start-duel i {
  font-style: normal;
}

.rules-toggle {
  display: block;
  margin: 0.8rem auto 0;
  color: #8a9e92;
  font-size: 0.62rem;
}

.rules-card {
  max-width: 620px;
  margin: 0.7rem auto 0;
  padding: 0.8rem 1rem;
  border-radius: 11px;
  background: #fff;
  color: #7f9589;
  font-size: 0.68rem;
  line-height: 1.7;
  text-align: center;
}

/* 双栏答题 */
.duel-screen {
  padding: clamp(0.8rem, 1.8vw, 1.4rem);
}

.duel-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: clamp(0.8rem, 1.4vw, 1.2rem);
  max-width: 1900px;
  margin: 0 auto;
}

.duel-side {
  min-height: calc(100vh - 110px);
  display: flex;
  flex-direction: column;
  padding: clamp(1rem, 2vw, 1.6rem);
  border-radius: 20px;
  border: 1px solid rgba(26, 67, 47, 0.1);
  background: #fff;
  box-shadow: 0 6px 18px rgba(42, 78, 59, 0.04);
}

.side-host {
  border-top: 4px solid #20bd95;
}

.side-guest {
  border-top: 4px solid #ef9a68;
}

.side-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.8rem;
}

.side-id {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  min-width: 0;
}

.side-id > div {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.side-role {
  color: #91a69a;
  font-size: 0.55rem;
  font-weight: 700;
}

.side-role.guest {
  color: #c08a67;
}

.side-id strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: clamp(0.9rem, 1.4vw, 1.15rem);
  color: #1f3d31;
}

.side-score {
  flex: none;
  color: #0b9474;
  font-size: clamp(1.6rem, 3vw, 2.5rem);
  font-weight: 800;
  line-height: 1;
}

.side-score small {
  font-size: 0.58rem;
  font-weight: 400;
  color: #8da79b;
  margin-left: 0.15rem;
}

.side-guest .side-score {
  color: #c37645;
}

.side-progress {
  height: 3px;
  margin: 0.8rem 0 1.1rem;
  border-radius: 99px;
  background: #eef5f0;
  overflow: hidden;
}

.side-progress i {
  display: block;
  height: 100%;
  background: #20bd95;
  transition: width 0.18s linear;
}

.side-progress.guest i {
  background: #ef9a68;
}

.side-question-body {
  flex: 1;
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-height: 0;
}

.q-meta {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
  color: #8da79b;
  font-size: 0.6rem;
}

.q-meta > span:first-child {
  padding: 0.2rem 0.48rem;
  border-radius: 5px;
  background: #eaf9f2;
  color: #0f9d79;
}

.side-guest .q-meta > span:first-child {
  background: #fff2e8;
  color: #c37645;
}

.q-mode {
  margin-left: auto;
}

.q-title {
  margin: clamp(0.8rem, 2vh, 1.3rem) 0 clamp(1rem, 2.5vh, 1.6rem);
  color: #1c3a2d;
  font-size: clamp(1.1rem, 2.2vw, 1.75rem);
  line-height: 1.6;
  font-weight: 700;
}

.options {
  display: flex;
  flex-direction: column;
  gap: clamp(0.45rem, 1vh, 0.65rem);
}

.option {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  width: 100%;
  padding: clamp(0.65rem, 1.5vh, 0.95rem) 0.85rem;
  border: 1px solid rgba(26, 67, 47, 0.12);
  border-radius: 11px;
  background: #fbfdfb;
  text-align: left;
  color: #3d5b4d;
  transition:
    border-color 0.12s ease,
    background-color 0.12s ease;
}

.option:hover {
  border-color: rgba(18, 163, 124, 0.3);
  background: #f6fcf8;
}

.option > span {
  flex: none;
  width: 27px;
  height: 27px;
  display: grid;
  place-items: center;
  border-radius: 7px;
  background: #f0f8f3;
  color: #0f9d79;
  font-size: 0.7rem;
  font-weight: 800;
}

.option > b {
  flex: 1;
  font-size: clamp(0.75rem, 1.25vw, 0.9rem);
  font-weight: 500;
  line-height: 1.5;
}

.option.selected {
  border-color: rgba(18, 163, 124, 0.45);
  background: #eaf9f2;
}

.option.guest > span {
  color: #c37645;
  background: #fff5ed;
}

.option.guest.selected {
  border-color: rgba(218, 142, 93, 0.4);
  background: #fff5ed;
}

.submit-answer,
.side-next {
  width: 100%;
  margin-top: 1rem;
  padding: 0.78rem;
  border-radius: 10px;
  background: linear-gradient(135deg, #20bd95, #0b9474);
  color: #fff;
  font-size: 0.78rem;
  font-weight: 700;
}

.submit-answer:disabled,
.side-next:disabled {
  opacity: 0.5;
}

.submit-answer.guest,
.side-next.guest {
  background: linear-gradient(135deg, #f0a476, #d67d4e);
}

.input-answer {
  display: flex;
  gap: 0.55rem;
}

.input-answer input {
  flex: 1;
  padding: 0.75rem;
  border: 1px solid rgba(26, 67, 47, 0.12);
  border-radius: 10px;
  background: #fbfdfb;
  font-size: 0.8rem;
}

.input-answer button {
  flex: none;
  padding: 0 1rem;
  border-radius: 10px;
  background: #0f9d79;
  color: #fff;
  font-size: 0.72rem;
}

.input-answer.guest button {
  background: #d67d4e;
}

.side-hint {
  margin: auto 0 0;
  padding-top: 1.2rem;
  color: #a3b3a9;
  font-size: 0.58rem;
  text-align: center;
}

.side-hint.guest {
  color: #c3a38d;
}

.side-reveal {
  flex: 1;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.reveal-verdict {
  align-self: flex-start;
  padding: 0.3rem 0.7rem;
  border-radius: 999px;
  font-size: 0.7rem;
  font-weight: 800;
}

.reveal-verdict.good {
  color: #087f63;
  background: #eaf9f2;
}

.reveal-verdict.bad {
  color: #c84a31;
  background: #fff0ec;
}

.reveal-points {
  margin-top: 0.4rem;
  color: #0b9474;
  font-size: 1.2rem;
}

.reveal-points.guest {
  color: #c37645;
}

.reveal-options {
  display: flex;
  flex-direction: column;
  gap: 0.4rem;
  margin-top: 0.9rem;
}

.reveal-option {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.55rem 0.65rem;
  border-radius: 8px;
  border: 1px solid transparent;
  background: #f8fbf9;
  color: #4d6759;
  font-size: 0.72rem;
}

.reveal-option > span {
  width: 22px;
  height: 22px;
  display: grid;
  place-items: center;
  border-radius: 6px;
  background: #eef6f1;
  color: #0f9d79;
  font-size: 0.6rem;
  font-weight: 800;
}

.reveal-option.correct {
  border-color: rgba(18, 163, 124, 0.35);
  background: #eaf9f2;
}

.reveal-option.dimmed {
  opacity: 0.52;
}

.reveal-answer {
  margin-top: 0.8rem;
  padding: 0.7rem;
  border-radius: 8px;
  background: #f6fbf8;
  color: #6c8275;
  font-size: 0.72rem;
}

.reveal-answer b {
  color: #0f9d79;
}

.reveal-explain {
  margin-top: 0.7rem;
  padding: 0.7rem;
  border-radius: 8px;
  background: #f8fbf9;
}

.reveal-explain > span {
  color: #0f9d79;
  font-size: 0.55rem;
  font-weight: 800;
}

.reveal-explain p {
  margin: 0.25rem 0 0;
  color: #6c8275;
  font-size: 0.68rem;
  line-height: 1.65;
  white-space: pre-line;
}

.side-complete {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.4rem;
  text-align: center;
}

.complete-mark {
  width: 50px;
  height: 50px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: #eaf9f2;
  color: #0f9d79;
  font-size: 1.4rem;
  font-weight: 800;
}

.complete-mark.guest {
  background: #fff2e8;
  color: #c37645;
}

.side-complete strong {
  color: #315545;
  font-size: 0.9rem;
}

.side-complete p {
  margin: 0;
  color: #8da79b;
  font-size: 0.65rem;
}

.finish-bar {
  position: fixed;
  left: 50%;
  bottom: 1.6rem;
  transform: translateX(-50%);
  display: flex;
  align-items: center;
  gap: 0.8rem;
  padding: 0.7rem 0.8rem 0.7rem 1rem;
  border-radius: 999px;
  background: #173b2e;
  color: #fff;
  font-size: 0.7rem;
  box-shadow: 0 6px 16px rgba(23, 59, 46, 0.18);
  z-index: 20;
}

.finish-bar button {
  padding: 0.45rem 0.8rem;
  border-radius: 999px;
  background: #fff;
  color: #173b2e;
  font-size: 0.65rem;
  font-weight: 800;
}

/* 结果 */
.result-screen {
  min-height: calc(100vh - 62px);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 2rem 1rem;
  text-align: center;
}

.result-screen h1 {
  margin: 0.6rem 0 0.3rem;
  font-size: clamp(2rem, 4.5vw, 3.4rem);
  color: #173b2e;
}

.result-screen > p {
  margin: 0;
  color: #8da79b;
  font-size: 0.75rem;
}

.result-duel {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 1rem;
  width: min(700px, 100%);
  margin-top: 1.6rem;
}

.result-duel > div {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.25rem;
  padding: 1.2rem;
  border-radius: 18px;
  border: 1px solid rgba(26, 67, 47, 0.1);
  background: #fff;
}

.result-duel > div.winner {
  border-color: rgba(240, 183, 77, 0.4);
  background: #fffaf0;
}

.result-role {
  margin-top: 0.3rem;
  color: #9aada2;
  font-size: 0.55rem;
}

.result-duel strong,
.result-name {
  color: #24483a;
  font-size: 0.9rem;
}

.result-name:hover {
  color: #0b9474;
}

.result-duel b {
  color: #0b9474;
  font-size: 2rem;
}

.result-duel b small {
  color: #8da79b;
  font-size: 0.6rem;
  font-weight: 400;
}

.result-duel em {
  color: #8da79b;
  font-size: 0.6rem;
  font-style: normal;
}

.result-duel i {
  position: absolute;
  top: 0.7rem;
  right: 0.7rem;
  width: 24px;
  height: 24px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: #f0b74d;
  color: #fff;
  font-size: 0.6rem;
  font-style: normal;
  font-weight: 800;
}

.result-actions {
  display: flex;
  gap: 0.6rem;
  margin-top: 1.4rem;
}

@media (max-width: 900px) {
  .account-switch {
    display: flex;
    align-items: center;
    gap: 0.25rem;
    width: fit-content;
    margin: 0 auto 1rem;
    padding: 3px;
    border-radius: 999px;
    border: 1px solid rgba(26, 67, 47, 0.1);
    background: #fff;
  }

  .account-switch button {
    padding: 0.38rem 0.7rem;
    border-radius: 999px;
    color: #8a9e92;
    font-size: 0.62rem;
  }

  .account-switch button.active {
    background: #173b2e;
    color: #fff;
    font-weight: 700;
  }

  .account-switch span {
    padding: 0 0.45rem;
    color: #a3b3a9;
    font-size: 0.56rem;
  }

  .account-fields {
    display: flex;
    flex-direction: column;
    gap: 0.35rem;
    margin-top: 0.4rem;
  }

  .account-fields input {
    width: 100%;
    padding: 0.5rem 0.7rem;
    border: 1px solid rgba(196, 120, 72, 0.2);
    border-radius: 8px;
    background: #fff;
    color: #6d4a33;
    font-size: 0.72rem;
  }

  .account-password {
    position: relative;
  }

  .account-password input {
    padding-right: 3rem;
  }

  .account-password button {
    position: absolute;
    right: 0.6rem;
    top: 50%;
    transform: translateY(-50%);
    color: #b08a70;
    font-size: 0.56rem;
  }

  .setup-grid {
    grid-template-columns: 1fr;
  }

  .vs-badge {
    margin: 0 auto;
  }

  .setup-options {
    grid-template-columns: 1fr 1fr;
  }

  .duel-grid {
    gap: 0.6rem;
  }

  .duel-side {
    min-height: calc(100vh - 100px);
    padding: 0.85rem;
  }
}

/* 1080p/4K 大屏或用户偏好减少动态效果时，关闭非必要合成与动画。 */
@media (min-width: 1600px), (prefers-reduced-motion: reduce) {
  .face-topbar {
    background: #ffffff;
  }

  .player-setup,
  .duel-side,
  .start-duel,
  .finish-bar {
    box-shadow: none;
  }

  .side-progress i,
  .option {
    transition: none;
  }

  .side-reveal {
    animation: none;
  }
}

@media (max-width: 680px) {
  .face-topbar {
    padding: 0 0.8rem;
  }

  .top-score {
    display: none;
  }

  .top-guest {
    display: none;
  }

  .setup-options {
    grid-template-columns: 1fr;
  }

  .duel-screen {
    padding: 0.5rem;
  }

  .duel-grid {
    grid-template-columns: 1fr;
  }

  .duel-side {
    min-height: auto;
  }

  .result-duel {
    grid-template-columns: 1fr;
  }
}

@media (min-width: 1500px) {
  .duel-side {
    padding: 1.8rem 2rem;
  }

  .q-title {
    font-size: 2.15rem;
  }

  .q-meta {
    font-size: 0.68rem;
  }

  .option {
    padding: 1rem 1.05rem;
  }

  .option > b {
    font-size: 1.05rem;
  }

  .option > span {
    width: 31px;
    height: 31px;
    font-size: 0.78rem;
  }

  .submit-answer {
    padding: 0.9rem;
    font-size: 0.88rem;
  }
}
</style>
