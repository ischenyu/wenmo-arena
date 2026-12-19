import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '@/api'
import { useUIStore } from '@/stores/ui'
import { sfx } from '@/lib/sfx'
import type { ModeQuestion, PracticeAnswerResult, PracticeStart, Subject, Work } from '@/types'
import { useAuthStore } from '@/stores/auth'
import { useSocketStore } from '@/lib/socket'
import { useAppStore } from '@/stores/app'

export function usePractice() {
  type Phase = 'setup' | 'playing' | 'result'

  const router = useRouter()
  const ui = useUIStore()
  const auth = useAuthStore()
  const socket = useSocketStore()
  const app = useAppStore()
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
    mode: 'standard' as 'standard' | 'extreme',
    durationMinutes: 3,
  })
  const roundOptions = [5, 10, 15]
  const durationOptions = Array.from({ length: 10 }, (_, index) => index + 1)
  const remainingMs = ref(0)
  const answeredTotal = ref(0)
  const endsAt = ref(0)
  let clockTimer: number | undefined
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
  const answeredCount = computed(() => (config.mode === 'extreme' ? answeredTotal.value : index.value + (result.value ? 1 : 0)))
  const progress = computed(() => {
    if (config.mode === 'extreme') {
      const total = Math.max(1, config.durationMinutes * 60 * 1000)
      return Math.max(0, Math.min(100, 100 - (remainingMs.value / total) * 100))
    }
    return questions.value.length ? (index.value / questions.value.length) * 100 : 0
  })
  const accuracy = computed(() => {
    const total = config.mode === 'extreme' ? answeredCount.value : questions.value.length
    return total ? Math.round((correctCount.value / total) * 100) : 0
  })
  const timerLabel = computed(() => {
    const total = Math.max(0, Math.ceil(remainingMs.value / 1000))
    return `${String(Math.floor(total / 60)).padStart(2, '0')}:${String(total % 60).padStart(2, '0')}`
  })
  const isCorrect = computed(() => Boolean(result.value?.correct))
  function toggleDifficulty(value: number) {
    const at = config.difficulty.indexOf(value)
    if (at >= 0) config.difficulty.splice(at, 1)
    else config.difficulty.push(value)
  }

  function clearClock() {
    if (clockTimer) {
      window.clearInterval(clockTimer)
      clockTimer = undefined
    }
  }

  function startClock(at?: number) {
    clearClock()
    if (!at) return
    endsAt.value = at
    remainingMs.value = Math.max(0, at - Date.now())
    clockTimer = window.setInterval(() => {
      remainingMs.value = Math.max(0, endsAt.value - Date.now())
      if (remainingMs.value <= 0) {
        clearClock()
        finishExtreme()
      }
    }, 250)
  }

  function finishExtreme() {
    if (phase.value !== 'playing') return
    if (app.realtimeEnabled && sessionId.value) {
      void socket.request('practice_get', { sessionId: sessionId.value }).catch(() => undefined)
    }
    phase.value = 'result'
    result.value = null
    sfx.win()
    void auth.refresh()
  }

  async function startPractice() {
    if (starting.value) return
    starting.value = true
    try {
      sfx.start()
      const payload = {
        rounds: config.rounds,
        subject: config.subject,
        maxLevel: config.maxLevel,
        workIds: config.workId ? [config.workId] : [],
        qtypes: config.qtype ? [config.qtype] : [],
        difficulty: config.difficulty,
        mode: config.mode,
        durationMinutes: config.durationMinutes,
      }
      const data = app.realtimeEnabled
        ? await socket.request<PracticeStart>('practice_start', payload)
        : await api.startPractice(payload)
      sessionId.value = data.sessionId
      questions.value =
        data.mode === 'extreme' && data.question ? [data.question] : data.questions
      index.value = 0
      score.value = 0
      correctCount.value = 0
      answeredTotal.value = 0
      selected.value = null
      answerText.value = ''
      result.value = null
      phase.value = 'playing'
      if (data.mode === 'extreme' && data.endsAt) startClock(data.endsAt)
      else {
        endsAt.value = 0
        remainingMs.value = 0
        clearClock()
      }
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
      const payload = {
        sessionId: sessionId.value,
        questionId: question.value.id,
        index: question.value.mode === 'choice' ? selected.value : null,
        text: question.value.mode === 'input' ? answerText.value.trim() : '',
      }
      const data = app.realtimeEnabled
        ? await socket.request<PracticeAnswerResult>(
            'practice_answer',
            payload,
          )
        : await api.answerPractice(sessionId.value, payload)
      result.value = data
      answeredTotal.value = data.answered
      score.value = data.score
      correctCount.value = data.correctCount
      if (data.nextQuestion) {
        questions.value.push(data.nextQuestion)
      }
      if (data.timeUp) {
        clearClock()
        phase.value = 'result'
        result.value = null
        sfx.win()
        void auth.refresh()
        return
      }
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
      clearClock()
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
    clearClock()
    phase.value = 'setup'
    sessionId.value = ''
    questions.value = []
    result.value = null
    index.value = 0
    score.value = 0
    correctCount.value = 0
    answeredTotal.value = 0
    selected.value = null
    answerText.value = ''
    endsAt.value = 0
    remainingMs.value = 0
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
        api.allWorks({ subject: config.subject, maxLevel: config.maxLevel }),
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
  onBeforeUnmount(() => {
    window.removeEventListener('keydown', onKeydown)
    clearClock()
  })

  return {
    router,
    ui,
    auth,
    works,
    qtypes,
    subjects,
    phase,
    loading,
    starting,
    sessionId,
    questions,
    index,
    selected,
    answerText,
    result,
    score,
    correctCount,
    inputEl,
    config,
    roundOptions,
    durationOptions,
    remainingMs,
    timerLabel,
    answeredCount,
    difficultyOptions,
    workOptions,
    qtypeOptions,
    question,
    progress,
    accuracy,
    isCorrect,
    socket,
    app,
    toggleDifficulty,
    startPractice,
    submitAnswer,
    nextQuestion,
    restart,
    onKeydown,
    loadFilterData,
  }
}
