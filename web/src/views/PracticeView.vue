<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '@/lib/api'
import { useUIStore } from '@/stores/ui'
import { sfx } from '@/lib/sfx'
import type { ModeQuestion, PracticeAnswerResult, Subject, Work } from '@/types'
import PlayerAvatar from '@/components/PlayerAvatar.vue'
import BaseSelect from '@/components/BaseSelect.vue'
import SubjectChooser from '@/components/SubjectChooser.vue'
import { useAuthStore } from '@/stores/auth'

type Phase = 'setup' | 'playing' | 'result'

const router = useRouter()
const ui = useUIStore()
const auth = useAuthStore()
const works = ref<Work[]>([])
const qtypes = ref<string[]>([])
const subjects = ref<Subject[]>([])
const phase = ref<Phase>('setup')
const loading = ref(false)
const starting = ref(false)
const sessionId = ref('')
const questions = ref<ModeQuestion[]>([])
const index = ref(0)
const selected = ref<number | null>(null)
const answerText = ref('')
const result = ref<PracticeAnswerResult | null>(null)
const score = ref(0)
const correctCount = ref(0)
const inputEl = ref<HTMLInputElement | null>(null)

const config = reactive({
  rounds: 10,
  subject: 'chinese',
  maxLevel: 0,
  workId: 0,
  qtype: '',
  difficulty: [] as number[],
})
const roundOptions = [5, 10, 15]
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
const question = computed(() => questions.value[index.value] || null)
const progress = computed(() =>
  questions.value.length ? (index.value / questions.value.length) * 100 : 0,
)
const accuracy = computed(() =>
  questions.value.length ? Math.round((correctCount.value / questions.value.length) * 100) : 0,
)
const isCorrect = computed(() => Boolean(result.value?.correct))
function toggleDifficulty(value: number) {
  const at = config.difficulty.indexOf(value)
  if (at >= 0) config.difficulty.splice(at, 1)
  else config.difficulty.push(value)
}

async function startPractice() {
  if (starting.value) return
  starting.value = true
  try {
    sfx.start()
    const data = await api.startPractice({
      rounds: config.rounds,
      subject: config.subject,
      maxLevel: config.maxLevel,
      workIds: config.workId ? [config.workId] : [],
      qtypes: config.qtype ? [config.qtype] : [],
      difficulty: config.difficulty,
    })
    sessionId.value = data.sessionId
    questions.value = data.questions
    index.value = 0
    score.value = 0
    correctCount.value = 0
    selected.value = null
    answerText.value = ''
    result.value = null
    phase.value = 'playing'
    await nextTick()
    inputEl.value?.focus()
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '练习加载失败')
  } finally {
    starting.value = false
  }
}

async function submitAnswer() {
  if (!question.value || !sessionId.value || result.value || loading.value) return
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
    const data = await api.answerPractice(sessionId.value, {
      questionId: question.value.id,
      index: question.value.mode === 'choice' ? selected.value : null,
      text: question.value.mode === 'input' ? answerText.value.trim() : '',
    })
    result.value = data
    score.value = data.score
    correctCount.value = data.correctCount
    if (data.correct) sfx.correct()
    else sfx.wrong()
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '提交失败')
  } finally {
    loading.value = false
  }
}

function nextQuestion() {
  if (!result.value) return
  if (result.value.finished) {
    phase.value = 'result'
    sfx.win()
    void auth.refresh()
    return
  }
  index.value++
  selected.value = null
  answerText.value = ''
  result.value = null
  sfx.click()
  void nextTick(() => inputEl.value?.focus())
}

function restart() {
  phase.value = 'setup'
  sessionId.value = ''
  questions.value = []
  result.value = null
  index.value = 0
  score.value = 0
  correctCount.value = 0
  selected.value = null
  answerText.value = ''
}

function onKeydown(event: KeyboardEvent) {
  if (event.target instanceof HTMLInputElement || event.target instanceof HTMLTextAreaElement)
    return
  if (phase.value !== 'playing' || result.value) return
  if (question.value?.mode !== 'choice') return
  const key = event.key.toUpperCase()
  const idx = ['A', 'B', 'C', 'D'].indexOf(key)
  if (idx >= 0) {
    selected.value = idx
    sfx.click()
  }
  if (event.key === 'Enter') void submitAnswer()
}

async function loadFilterData() {
  try {
    const [workData, typeData] = await Promise.all([
      api.works({ pageSize: 100, subject: config.subject, maxLevel: config.maxLevel }),
      api.questionTypes(config.subject),
    ])
    works.value = workData.items
    qtypes.value = typeData.items
  } catch {
    /* 默认全题库也能练习 */
  }
}

watch(
  () => [config.subject, config.maxLevel],
  () => {
    config.workId = 0
    config.qtype = ''
    config.difficulty = []
    void loadFilterData()
  },
)

onMounted(async () => {
  window.addEventListener('keydown', onKeydown)
  try {
    const data = await api.subjects()
    subjects.value = data.items
  } catch {
    /* 使用默认语文科目 */
  }
  await loadFilterData()
})
onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))
</script>

<template>
  <div class="page practice-page">
    <div class="container">
      <header class="practice-head">
        <div>
          <span class="eyebrow">单人练习</span>
          <h1>自己练一练，<span>答案马上见分晓</span></h1>
          <p>不用等朋友，也不影响排行榜。选好范围就开始。</p>
        </div>
        <div class="practice-user">
          <PlayerAvatar
            :id="auth.user?.id"
            :nickname="auth.user?.nickname"
            :size="38"
            :ring="false"
          />
          <span>{{ auth.user?.nickname }}</span>
        </div>
      </header>

      <section v-if="phase === 'setup'" class="practice-setup panel">
        <div class="setup-title">
          <div class="setup-icon">练</div>
          <div>
            <h2>来一组练习</h2>
            <p>做完马上看答案和解析。</p>
          </div>
        </div>
        <div class="subject-block">
          <SubjectChooser
            v-model:subject="config.subject"
            v-model:max-level="config.maxLevel"
            :subjects="subjects"
          />
        </div>
        <div class="setup-grid">
          <div class="field">
            <label>题目数量</label>
            <div class="segmented large">
              <button
                v-for="n in roundOptions"
                :key="n"
                type="button"
                :class="{ active: config.rounds === n }"
                @click="config.rounds = n"
              >
                {{ n }} 题
              </button>
            </div>
          </div>
          <div class="field">
            <label>篇目范围</label>
            <BaseSelect
              v-model="config.workId"
              :options="workOptions"
              placeholder="全部题库"
              aria-label="选择篇目范围"
            />
          </div>
          <div class="field">
            <label>题型</label>
            <BaseSelect
              v-model="config.qtype"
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
                :class="{ active: config.difficulty.includes(item.value) }"
                @click="toggleDifficulty(item.value)"
              >
                {{ item.label }}
              </button>
            </div>
          </div>
        </div>
        <div class="setup-foot">
          <p>练习成绩只在本页展示，不会计入排行榜。</p>
          <button type="button" class="btn btn-lg" :disabled="starting" @click="startPractice">
            <span v-if="starting" class="spinner" />
            {{ starting ? '正在出题…' : '开始练习' }}
          </button>
        </div>
      </section>

      <div v-else-if="phase === 'playing' && question" class="practice-stage">
        <section class="practice-main">
          <div class="practice-progress">
            <button type="button" class="back-text" @click="restart">← 重新设置</button>
            <div class="progress-line"><i :style="{ width: `${progress}%` }" /></div>
            <span>第 {{ index + 1 }} / {{ questions.length }} 题</span>
            <span class="practice-score">{{ score }} 分</span>
          </div>

          <article class="practice-card panel">
            <div class="p-meta">
              <span class="p-type">{{ question.qtype }}</span>
              <span class="p-work">{{ question.workTitle }}</span>
              <span class="p-diff">
                <i v-for="n in 3" :key="n" :class="{ lit: n <= question.difficulty }" />
              </span>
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
                <button type="submit" class="btn">提交</button>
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
                <span :class="['verdict', isCorrect ? 'good' : 'bad']">{{
                  isCorrect ? '答对啦！' : '答错了'
                }}</span>
                <b v-if="isCorrect">+{{ result.points }} 分</b>
                <span class="p-next-hint">看看解析，再继续</span>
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
                  ><span :class="isCorrect ? 'good-text' : 'bad-text'">{{
                    result.selectedText
                  }}</span>
                </div>
              </div>
              <div class="p-explanation">
                <span>解析</span>
                <p>{{ result.explanation || '暂无解析，结合课本再理解一下。' }}</p>
              </div>
              <button type="button" class="btn p-next" @click="nextQuestion">
                {{ result.finished ? '看看成绩' : '下一题' }} →
              </button>
            </div>
          </article>
        </section>

        <aside class="practice-side panel">
          <span class="eyebrow">本次练习</span>
          <div class="side-score">{{ score }}<small> 分</small></div>
          <div class="side-stats">
            <div>
              <b>{{ correctCount }}</b><span>答对</span>
            </div>
            <div>
              <b>{{ index + (result ? 1 : 0) }}</b><span>已答</span>
            </div>
            <div>
              <b>{{ questions.length }}</b><span>总题数</span>
            </div>
          </div>
          <div class="side-tip">选好答案再提交。练习不扣分，答错也能马上看解析。</div>
          <button type="button" class="btn btn-ghost side-leave" @click="router.push('/')">
            回首页
          </button>
        </aside>
      </div>

      <section v-else-if="phase === 'result'" class="practice-result panel">
        <div class="result-badge">
          {{ accuracy >= 80 ? '太强了' : accuracy >= 60 ? '不错哦' : '再练练' }}
        </div>
        <h2>这组练习完成啦</h2>
        <p>共 {{ questions.length }} 题，答对 {{ correctCount }} 题，正确率 {{ accuracy }}%。</p>
        <div class="result-score">{{ score }} <small>分</small></div>
        <div class="result-breakdown">
          <div>
            <b>{{ correctCount }}</b><span>答对</span>
          </div>
          <div>
            <b>{{ questions.length - correctCount }}</b><span>答错</span>
          </div>
          <div>
            <b>{{ accuracy }}%</b><span>正确率</span>
          </div>
        </div>
        <div class="result-actions">
          <button type="button" class="btn btn-ghost" @click="router.push('/')">回首页</button>
          <button type="button" class="btn" @click="restart">再来一组</button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.practice-page {
  min-height: 100vh;
}

.practice-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1rem;
  padding: 1.2rem 0 1.6rem;
}

.practice-head h1 {
  margin: 0.45rem 0 0.5rem;
  font-size: clamp(1.9rem, 4vw, 2.9rem);
  font-weight: 800;
  letter-spacing: -0.02em;
}

.practice-head h1 span {
  color: var(--gold);
}

.practice-head p {
  margin: 0;
  color: var(--muted);
  font-size: 0.8rem;
}

.practice-user {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  color: var(--text-soft);
  font-size: 0.72rem;
}

.practice-setup {
  max-width: 760px;
  margin: 1rem auto 3rem;
  padding: clamp(1.3rem, 4vw, 2.2rem);
}

.setup-title {
  display: flex;
  align-items: center;
  gap: 0.8rem;
  margin-bottom: 1.6rem;
}

.setup-icon {
  width: 44px;
  height: 44px;
  display: grid;
  place-items: center;
  border-radius: 14px;
  background: #e8f9f1;
  color: #0f9d79;
  font-weight: 800;
}

.setup-title h2 {
  margin: 0;
  font-size: 1.35rem;
}

.setup-title p {
  margin: 0.15rem 0 0;
  color: var(--muted);
  font-size: 0.72rem;
}

.subject-block {
  margin-bottom: 1rem;
  padding: 0.8rem;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.018);
}

.setup-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 1rem;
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
  width: 34px;
  height: 29px;
  border-radius: 999px;
  color: var(--muted);
  font-size: 0.7rem;
  transition: all 0.2s ease;
}

.segmented button.active {
  color: #ffffff;
  background: linear-gradient(135deg, #20bd95, #0b9474);
  font-weight: 700;
}

.segmented.large {
  justify-content: flex-start;
}

.segmented.large button {
  width: auto;
  padding: 0 0.9rem;
}

.choice-chips {
  display: flex;
  gap: 0.4rem;
  flex-wrap: wrap;
}

.choice-chips button {
  padding: 0.55rem 0.85rem;
  border-radius: 9px;
  border: 1px solid var(--border);
  background: #fff;
  color: var(--muted);
  font-size: 0.7rem;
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
  margin-top: 1.8rem;
  padding-top: 1.2rem;
  border-top: 1px solid var(--border);
}

.setup-foot p {
  margin: 0;
  color: var(--muted);
  font-size: 0.66rem;
}

.practice-stage {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 270px;
  gap: 1rem;
  align-items: start;
  padding-bottom: 3rem;
}

.practice-main {
  min-width: 0;
}

.practice-progress {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  padding: 0 0.2rem 0.8rem;
  color: var(--muted);
  font-size: 0.66rem;
}

.back-text {
  color: var(--muted);
  font-size: 0.65rem;
  white-space: nowrap;
}

.back-text:hover {
  color: var(--gold-bright);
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
  transition: width 0.3s ease;
}

.practice-score {
  color: #0b9474;
  font-weight: 800;
}

.practice-card {
  padding: clamp(1.3rem, 3.5vw, 2.1rem);
}

.p-meta {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  flex-wrap: wrap;
}

.p-type {
  padding: 0.22rem 0.55rem;
  border-radius: 6px;
  background: #eaf9f2;
  color: #087f63;
  font-size: 0.6rem;
}

.p-work {
  color: var(--muted);
  font-size: 0.62rem;
}

.p-diff {
  display: flex;
  gap: 2px;
}

.p-diff i {
  width: 9px;
  height: 3px;
  border-radius: 2px;
  background: #e3ece6;
}

.p-diff i.lit {
  background: #20bd95;
}

.p-mode {
  margin-left: auto;
  color: var(--muted);
  font-size: 0.56rem;
}

.practice-card h2 {
  margin: 1.3rem 0 1.6rem;
  font-size: clamp(1.15rem, 2.2vw, 1.55rem);
  line-height: 1.7;
  font-weight: 700;
  color: var(--text);
}

.p-options {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.p-option {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  width: 100%;
  padding: 0.85rem 0.95rem;
  border: 1px solid rgba(26, 67, 47, 0.12);
  border-radius: 12px;
  background: #fbfdfb;
  text-align: left;
  color: var(--text-soft);
  transition: all 0.2s ease;
}

.p-option > span {
  flex: none;
  width: 27px;
  height: 27px;
  display: grid;
  place-items: center;
  border-radius: 8px;
  background: #f1f8f4;
  color: #0f9d79;
  font-weight: 800;
  font-size: 0.72rem;
}

.p-option > b {
  flex: 1;
  font-size: 0.82rem;
  font-weight: 500;
  line-height: 1.55;
}

.p-option:hover:not(.dimmed) {
  border-color: rgba(18, 163, 124, 0.35);
  background: #f4fcf7;
  transform: translateX(3px);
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
  font-size: 0.56rem;
  color: #0f9d79;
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
  margin-top: 0.4rem;
  align-self: flex-end;
}

.verdict {
  padding: 0.28rem 0.65rem;
  border-radius: 999px;
  font-size: 0.7rem;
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

.p-result {
  animation: fade-in 0.25s ease;
}

.p-result-head {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  margin-bottom: 1rem;
}

.p-result-head b {
  color: #0f9d79;
  font-size: 0.9rem;
}

.p-next-hint {
  margin-left: auto;
  color: var(--muted);
  font-size: 0.6rem;
}

.p-options.reveal .p-option {
  cursor: default;
}

.p-answer-compare {
  display: flex;
  gap: 2rem;
  padding: 0.9rem;
  border-radius: 10px;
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
  font-size: 0.58rem;
}

.p-answer-compare strong {
  color: #0f9d79;
  font-size: 0.9rem;
}

.p-answer-compare span {
  font-size: 0.82rem;
}

.good-text {
  color: #0f9d79;
}

.bad-text {
  color: #c84a31;
}

.p-explanation {
  margin-top: 0.9rem;
  padding: 0.8rem;
  border-radius: 10px;
  background: #f7fbf8;
  border: 1px solid rgba(18, 163, 124, 0.1);
}

.p-explanation > span {
  display: inline-block;
  padding: 0.12rem 0.4rem;
  border-radius: 4px;
  background: #eaf9f2;
  color: #0f9d79;
  font-size: 0.56rem;
  font-weight: 700;
}

.p-explanation p {
  margin: 0.45rem 0 0;
  color: var(--text-soft);
  font-size: 0.72rem;
  line-height: 1.7;
  white-space: pre-line;
}

.p-next {
  margin-top: 1rem;
  width: 100%;
}

.practice-side {
  position: sticky;
  top: calc(var(--header-h) + 1rem);
  padding: 1.15rem;
}

.side-score {
  margin-top: 0.35rem;
  font-size: 2.4rem;
  font-weight: 800;
  color: #0b9474;
  line-height: 1.1;
}

.side-score small {
  color: var(--muted);
  font-size: 0.65rem;
  font-weight: 400;
}

.side-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 0.4rem;
  margin-top: 0.8rem;
  padding: 0.8rem 0;
  border-top: 1px solid var(--border);
  border-bottom: 1px solid var(--border);
}

.side-stats div {
  display: flex;
  flex-direction: column;
  gap: 0.14rem;
}

.side-stats b {
  font-size: 0.95rem;
  color: var(--text);
}

.side-stats span {
  color: var(--muted);
  font-size: 0.56rem;
}

.side-tip {
  margin-top: 0.85rem;
  color: var(--muted);
  font-size: 0.64rem;
  line-height: 1.7;
}

.side-leave {
  width: 100%;
  margin-top: 1rem;
}

.practice-result {
  max-width: 560px;
  margin: 4rem auto;
  padding: 2.2rem;
  text-align: center;
}

.result-badge {
  display: inline-block;
  padding: 0.32rem 0.8rem;
  border-radius: 999px;
  background: #fff5dc;
  color: #b47a13;
  font-size: 0.66rem;
  font-weight: 700;
}

.practice-result h2 {
  margin: 0.8rem 0 0.4rem;
  font-size: 1.7rem;
}

.practice-result p {
  margin: 0;
  color: var(--muted);
  font-size: 0.75rem;
}

.result-score {
  margin: 1.2rem 0;
  color: #0b9474;
  font-size: 3.6rem;
  font-weight: 800;
  line-height: 1;
}

.result-score small {
  font-size: 0.8rem;
  color: var(--muted);
  font-weight: 400;
}

.result-breakdown {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 0.5rem;
  padding: 1rem 0;
  border-top: 1px solid var(--border);
  border-bottom: 1px solid var(--border);
}

.result-breakdown div {
  display: flex;
  flex-direction: column;
  gap: 0.15rem;
}

.result-breakdown b {
  font-size: 1.15rem;
  color: var(--text);
}

.result-breakdown span {
  color: var(--muted);
  font-size: 0.58rem;
}

.result-actions {
  display: flex;
  justify-content: center;
  gap: 0.6rem;
  margin-top: 1.3rem;
}

@media (max-width: 800px) {
  .practice-head {
    align-items: flex-start;
    flex-direction: column;
  }

  .practice-user {
    display: none;
  }

  .practice-stage {
    grid-template-columns: 1fr;
  }

  .practice-side {
    position: static;
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 0.6rem;
  }

  .practice-side .eyebrow,
  .practice-side .side-score,
  .practice-side .side-stats {
    grid-column: 1 / -1;
  }

  .side-tip {
    margin: 0;
  }

  .side-leave {
    margin: 0;
    align-self: end;
  }
}

@media (max-width: 560px) {
  .setup-grid {
    grid-template-columns: 1fr;
  }

  .setup-foot {
    align-items: flex-start;
    flex-direction: column;
  }

  .setup-foot .btn {
    width: 100%;
  }

  .practice-head h1 {
    font-size: 1.9rem;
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
}
</style>
