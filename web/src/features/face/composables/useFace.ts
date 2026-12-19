import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import { useSocketStore } from '@/lib/socket'
import { useAppStore } from '@/stores/app'
import { sfx } from '@/lib/sfx'
import type { FaceReveal, FaceState, ModeQuestion, Subject, Work } from '@/types'

export function useFace() {
  type Phase = 'setup' | 'playing' | 'result'
  type Side = 'host' | 'guest'
  const STORAGE_KEY = 'wenmo.face.match'

  const router = useRouter()
  const auth = useAuthStore()
  const ui = useUIStore()
  const socket = useSocketStore()
  const app = useAppStore()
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
    mode: 'standard' as 'standard' | 'extreme',
    durationMinutes: 3,
  })
  const roundOptions = [4, 6, 8, 10]
  const durationOptions = Array.from({ length: 10 }, (_, index) => index + 1)
  const endsAt = ref(0)
  const remainingMs = ref(0)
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
  const timerLabel = computed(() => {
    const total = Math.max(0, Math.ceil(remainingMs.value / 1000))
    return `${String(Math.floor(total / 60)).padStart(2, '0')}:${String(total % 60).padStart(2, '0')}`
  })

  function toggleDifficulty(value: number) {
    const at = form.difficulty.indexOf(value)
    if (at >= 0) form.difficulty.splice(at, 1)
    else form.difficulty.push(value)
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
    if (!state.value) return
    const matchId = state.value.matchId
    if (app.realtimeEnabled) {
      void socket
        .request<FaceState>('face_get', { matchId })
        .then((data) => {
          state.value = data
        })
        .catch(() => undefined)
    }
    phase.value = 'result'
    sfx.win()
    void auth.refresh()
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
        mode: form.mode,
        durationMinutes: form.durationMinutes,
      }
      const data = app.realtimeEnabled
        ? await socket.request<FaceState>(
            accountMode.value ? 'face_start_online' : 'face_start_local',
            accountMode.value
              ? {
                  ...common,
                  opponentUsername: form.opponentUsername.trim(),
                  opponentPassword: form.opponentPassword,
                }
              : { ...common, opponentNickname: form.opponentNickname.trim() },
          )
        : accountMode.value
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
      if (data.mode === 'extreme' && data.endsAt) startClock(data.endsAt)
      else {
        endsAt.value = 0
        remainingMs.value = 0
        clearClock()
      }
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
      const payload = {
        matchId: state.value.matchId,
        guestToken: side === 'guest' ? guestToken.value : undefined,
        questionId: question.id,
        index: question.mode === 'choice' ? selected.value : null,
        text: question.mode === 'input' ? text.value.trim() : '',
      }
      const data = app.realtimeEnabled
        ? await socket.request<FaceState>('face_answer', payload)
        : await api.answerFaceToFace(state.value.matchId, payload)
      state.value = data
      if (data.reveal) {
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
      }
      if (data.status === 'finished') {
        clearClock()
        sfx.win()
        if (data.mode === 'extreme') phase.value = 'result'
      }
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
      const data = app.realtimeEnabled
        ? await socket.request<FaceState>('face_ready', {
            matchId: state.value.matchId,
            guestToken: side === 'guest' ? guestToken.value : undefined,
          })
        : await api.readyFaceToFace(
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
    clearClock()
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
      const data = app.realtimeEnabled
        ? await socket.request<FaceState>('face_get', { matchId: saved.matchId })
        : await api.getFaceToFace(saved.matchId)
      guestToken.value = saved.guestToken || ''
      state.value = data
      phase.value = data.status === 'finished' ? 'result' : 'playing'
      if (data.mode === 'extreme' && data.endsAt) startClock(data.endsAt)
    } catch {
      sessionStorage.removeItem(STORAGE_KEY)
    }
  }

  async function loadFilterData() {
    const [workData, typeData] = await Promise.all([
      api
        .allWorks({ subject: form.subject, maxLevel: form.maxLevel })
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

  return {
    STORAGE_KEY,
    router,
    auth,
    ui,
    works,
    qtypes,
    subjects,
    phase,
    starting,
    state,
    guestToken,
    showRules,
    hostResult,
    guestResult,
    hostRevealQuestion,
    guestRevealQuestion,
    hostSelected,
    guestSelected,
    hostText,
    guestText,
    hostLoading,
    guestLoading,
    hostNextLoading,
    guestNextLoading,
    accountMode,
    showPassword,
    socket,
    app,
    form,
    roundOptions,
    durationOptions,
    timerLabel,
    difficultyOptions,
    workOptions,
    qtypeOptions,
    host,
    guest,
    finished,
    winner,
    isDraw,
    toggleDifficulty,
    start,
    sideOf,
    selectedOf,
    textOf,
    submit,
    clearSideResult,
    next,
    clearResults,
    showFinal,
    reset,
    choose,
    restore,
    loadFilterData,
  }
}
