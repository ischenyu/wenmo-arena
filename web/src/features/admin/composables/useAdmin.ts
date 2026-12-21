import { computed, onMounted, reactive, ref, watch } from 'vue'
import { api } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import type {
  ActivityOverview,
  AdminStats,
  Page,
  PlayerActivityDetail,
  PlayerActivitySummary,
  Question,
  RiskSuspect,
  Subject,
  User,
  Work,
} from '@/types'

export function useAdmin() {
  const auth = useAuthStore()
  const ui = useUIStore()

  type Tab = 'overview' | 'works' | 'questions' | 'users' | 'analytics' | 'risk'
  const tab = ref<Tab>('overview')
  const stats = ref<AdminStats>({ users: 0, works: 0, questions: 0, matches: 0, activeToday: 0 })
  const qtypes = ref<string[]>([])
  const subjects = ref<Subject[]>([])
  const allWorks = ref<Work[]>([])
  const analyticsOverview = ref<ActivityOverview>({
    totalEvents: 0, todayEvents: 0, activeUsers: 0, totalAnswers: 0,
    correctAnswers: 0, totalPoints: 0, eventsByType: {}, eventsByMode: {},
  })
  const analyticsPage = ref<Page<PlayerActivitySummary>>({ items: [], total: 0, page: 1, pageSize: 15 })
  const analyticsLoading = ref(false)
  const analyticsSearch = ref('')
  const analyticsDetail = ref<PlayerActivityDetail | null>(null)
  const analyticsDetailOpen = ref(false)
  const riskItems = ref<RiskSuspect[]>([])
  const riskLoading = ref(false)
  const riskScanning = ref(false)
  const riskLastMarked = ref(0)

  const worksPage = ref<Page<Work>>({ items: [], total: 0, page: 1, pageSize: 10 })
  const worksLoading = ref(false)
  const workSearch = ref('')
  const workStatus = ref('all')
  const workPage = ref(1)

  const questionsPage = ref<Page<Question>>({ items: [], total: 0, page: 1, pageSize: 12 })
  const questionsLoading = ref(false)
  const questionSearch = ref('')
  const questionWork = ref(0)
  const questionType = ref('')
  const questionStatus = ref('all')
  const questionPage = ref(1)

  const usersPage = ref<Page<User>>({ items: [], total: 0, page: 1, pageSize: 12 })
  const usersLoading = ref(false)
  const userSearch = ref('')
  const userPage = ref(1)

  const workModal = ref(false)
  const workEditing = ref<Work | null>(null)
  const workSaving = ref(false)
  const workForm = reactive<{
    title: string
    subject: string
    levelRank: number
    levelName: string
    book: string
    unit: string
    description: string
    difficulty: number
    status: 'published' | 'draft'
  }>({
    title: '',
    subject: 'chinese',
    levelRank: 0,
    levelName: '',
    book: '',
    unit: '',
    description: '',
    difficulty: 2,
    status: 'published',
  })

  const workLevels = computed(
    () => subjects.value.find((item) => item.code === workForm.subject)?.levels || [],
  )

  const questionModal = ref(false)
  const questionEditing = ref<Question | null>(null)
  const questionSaving = ref(false)
  const questionForm = reactive({
    workId: 0,
    qtype: '实词',
    question: '',
    mode: 'choice' as 'choice' | 'input',
    options: ['', '', '', ''],
    answerIndex: 0,
    answerText: '',
    answerAccept: '',
    explanation: '',
    difficulty: 2,
    status: 'published',
  })

  const confirmOpen = ref(false)
  const confirmText = ref('')
  const confirmAction = ref<(() => Promise<void>) | null>(null)

  let searchTimer: number | undefined

  const tabs = [
    { key: 'overview' as Tab, label: '数据概览' },
    { key: 'works' as Tab, label: '作品管理' },
    { key: 'questions' as Tab, label: '题目管理' },
    { key: 'users' as Tab, label: '用户管理' },
    { key: 'analytics' as Tab, label: '行为统计' },
    { key: 'risk' as Tab, label: '风控审计' },
  ]

  const tabTitle = computed(() => tabs.find((t) => t.key === tab.value)?.label || '')

  async function loadStats() {
    try {
      stats.value = await api.adminStats()
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '概览加载失败')
    }
  }

  async function loadWorks() {
    worksLoading.value = true
    try {
      worksPage.value = await api.adminWorks({
        page: workPage.value,
        pageSize: 10,
        search: workSearch.value.trim(),
        status: workStatus.value,
      })
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '作品加载失败')
    } finally {
      worksLoading.value = false
    }
  }

  async function loadAllWorks() {
    try {
      const items: Work[] = []
      let page = 1
      let total = 0
      do {
        const data = await api.adminWorks({ page, pageSize: 100, status: 'all' })
        items.push(...data.items)
        total = data.total
        if (!data.items.length) break
        page += 1
      } while (items.length < total)
      allWorks.value = items
    } catch {
      /* 下拉列表可稍后重试 */
    }
  }

  async function loadQuestions() {
    questionsLoading.value = true
    try {
      questionsPage.value = await api.adminQuestions({
        page: questionPage.value,
        pageSize: 12,
        search: questionSearch.value.trim(),
        workId: questionWork.value || undefined,
        qtype: questionType.value,
        status: questionStatus.value,
      })
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '题目加载失败')
    } finally {
      questionsLoading.value = false
    }
  }

  async function loadUsers() {
    usersLoading.value = true
    try {
      usersPage.value = await api.adminUsers({
        page: userPage.value,
        pageSize: 12,
        search: userSearch.value.trim(),
      })
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '用户加载失败')
    } finally {
      usersLoading.value = false
    }
  }

  function debounceSearch(kind: 'works' | 'questions' | 'users') {
    if (searchTimer) clearTimeout(searchTimer)
    searchTimer = window.setTimeout(() => {
      if (kind === 'works') {
        workPage.value = 1
        void loadWorks()
      } else if (kind === 'questions') {
        questionPage.value = 1
        void loadQuestions()
      } else {
        userPage.value = 1
        void loadUsers()
      }
    }, 320)
  }

  function onWorkStatusChange() {
    workPage.value = 1
    void loadWorks()
  }

  function onQuestionFilterChange() {
    questionPage.value = 1
    void loadQuestions()
  }

  function changeWorkPage(page: number) {
    workPage.value = page
    void loadWorks()
  }

  function changeQuestionPage(page: number) {
    questionPage.value = page
    void loadQuestions()
  }

  function changeUserPage(page: number) {
    userPage.value = page
    void loadUsers()
  }

  function switchTab(next: Tab) {
    tab.value = next
    if (next === 'works' && !worksPage.value.items.length) void loadWorks()
    if (next === 'questions' && !questionsPage.value.items.length) void loadQuestions()
    if (next === 'users' && !usersPage.value.items.length) void loadUsers()
    if (next === 'analytics' && !analyticsPage.value.items.length) void loadAnalytics(1)
    if (next === 'risk' && !riskItems.value.length) void loadRisk()
  }

  async function loadRisk() {
    riskLoading.value = true
    try {
      const data = await api.riskSuspects()
      riskItems.value = data.items
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '风控清单加载失败')
    } finally {
      riskLoading.value = false
    }
  }

  async function scanRisk() {
    riskScanning.value = true
    try {
      const result = await api.riskScan()
      riskLastMarked.value = result.marked
      riskItems.value = result.items
      ui.success(`扫描完成，标记 ${result.marked} 个账号`)
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '风控扫描失败')
    } finally {
      riskScanning.value = false
    }
  }

  async function loadAnalytics(page = analyticsPage.value.page) {
    analyticsLoading.value = true
    try {
      const [overview, players] = await Promise.all([
        api.analyticsOverview(),
        api.analyticsPlayers({
          page,
          pageSize: analyticsPage.value.pageSize,
          search: analyticsSearch.value.trim(),
        }),
      ])
      analyticsOverview.value = overview
      analyticsPage.value = players
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '行为统计加载失败')
    } finally {
      analyticsLoading.value = false
    }
  }

  async function openAnalyticsPlayer(id: number) {
    try {
      analyticsDetail.value = await api.analyticsPlayer(id, 200)
      analyticsDetailOpen.value = true
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '玩家行为加载失败')
    }
  }

  function closeAnalyticsDetail() {
    analyticsDetailOpen.value = false
    analyticsDetail.value = null
  }

  function onWorkSubjectChange() {
    workForm.levelRank = 0
    workForm.levelName = ''
  }

  function onWorkLevelChange(rank: number) {
    workForm.levelRank = rank
    workForm.levelName = workLevels.value.find((level) => level.rank === rank)?.name || ''
  }

  function openWorkModal(work?: Work) {
    workEditing.value = work || null
    workForm.title = work?.title || ''
    workForm.subject = work?.subject || 'chinese'
    workForm.levelRank = work?.levelRank || 0
    workForm.levelName = work?.levelName || ''
    workForm.book = work?.book || ''
    workForm.unit = work?.unit || ''
    workForm.description = work?.description || ''
    workForm.difficulty = work?.difficulty || 2
    workForm.status = work?.status || 'published'
    workModal.value = true
  }

  async function saveWork() {
    if (!workForm.title.trim()) {
      ui.warning('请填写作品标题')
      return
    }
    workSaving.value = true
    try {
      if (workEditing.value) {
        await api.adminUpdateWork(workEditing.value.id, workForm)
        ui.success('作品已更新')
      } else {
        await api.adminCreateWork(workForm)
        ui.success('作品已创建')
      }
      workModal.value = false
      await Promise.all([loadWorks(), loadAllWorks(), loadStats()])
      if (tab.value === 'questions') await loadQuestions()
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '保存失败')
    } finally {
      workSaving.value = false
    }
  }

  function openQuestionFromOverview() {
    switchTab('questions')
    openQuestionModal()
  }

  function openQuestionModal(question?: Question) {
    questionEditing.value = question || null
    questionForm.workId = question?.workId || allWorks.value[0]?.id || 0
    questionForm.qtype = question?.qtype || qtypes.value[0] || '实词'
    questionForm.question = question?.question || ''
    questionForm.mode = question?.mode || 'choice'
    questionForm.options = [...(question?.options || ['', '', '', ''])] as string[]
    questionForm.answerIndex = question?.answerIndex ?? 0
    questionForm.answerText = question?.answerText || ''
    questionForm.answerAccept = question?.answerAccept || ''
    questionForm.explanation = question?.explanation || ''
    questionForm.difficulty = question?.difficulty || 2
    questionForm.status = question?.status || 'published'
    questionModal.value = true
  }

  async function saveQuestion() {
    if (!questionForm.workId) {
      ui.warning('请选择所属作品')
      return
    }
    if (!questionForm.question.trim()) {
      ui.warning('请填写题干')
      return
    }
    if (questionForm.mode === 'choice') {
      if (questionForm.options.some((o) => !o.trim())) {
        ui.warning('选择题需填写四个选项')
        return
      }
    } else if (!questionForm.answerText.trim()) {
      ui.warning('输入题需填写参考答案')
      return
    }
    questionSaving.value = true
    const payload = {
      workId: questionForm.workId,
      qtype: questionForm.qtype,
      question: questionForm.question.trim(),
      options: questionForm.mode === 'choice' ? questionForm.options.map((o) => o.trim()) : [],
      answerIndex: questionForm.mode === 'choice' ? questionForm.answerIndex : null,
      answerText: questionForm.answerText.trim(),
      answerAccept: questionForm.answerAccept.trim(),
      explanation: questionForm.explanation.trim(),
      difficulty: questionForm.difficulty,
      status: questionForm.status,
    }
    try {
      if (questionEditing.value) {
        await api.adminUpdateQuestion(questionEditing.value.id, payload)
        ui.success('题目已更新')
      } else {
        await api.adminCreateQuestion(payload)
        ui.success('题目已录入')
      }
      questionModal.value = false
      await Promise.all([loadQuestions(), loadStats(), loadAllWorks()])
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '保存失败')
    } finally {
      questionSaving.value = false
    }
  }

  function askDelete(text: string, action: () => Promise<void>) {
    confirmText.value = text
    confirmAction.value = action
    confirmOpen.value = true
  }

  async function runDelete() {
    if (!confirmAction.value) return
    const fn = confirmAction.value
    confirmOpen.value = false
    await fn()
  }

  function deleteWork(work: Work) {
    askDelete(
      `确定删除「${work.title}」及其全部 ${work.questionCount} 道题目吗？此操作不可撤销。`,
      async () => {
        try {
          await api.adminDeleteWork(work.id)
          ui.success('作品已删除')
          await Promise.all([loadWorks(), loadAllWorks(), loadStats(), loadQuestions()])
        } catch (error) {
          ui.error(error instanceof Error ? error.message : '删除失败')
        }
      },
    )
  }

  function deleteQuestion(q: Question) {
    askDelete(`确定删除题目「${q.question.slice(0, 28)}…」吗？`, async () => {
      try {
        await api.adminDeleteQuestion(q.id)
        ui.success('题目已删除')
        await Promise.all([loadQuestions(), loadStats(), loadAllWorks()])
      } catch (error) {
        ui.error(error instanceof Error ? error.message : '删除失败')
      }
    })
  }

  async function updateUser(user: User, payload: { role?: string; status?: string }) {
    try {
      await api.adminUpdateUser(user.id, payload)
      ui.success('账号已更新')
      await loadUsers()
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '更新失败')
    }
  }

  function statusLabel(status: string) {
    return status === 'disabled' ? '已停用' : '正常'
  }

  onMounted(async () => {
    const [, types, subjectData] = await Promise.all([
      loadStats(),
      api.questionTypes().catch(() => ({ items: [] as string[] })),
      api.subjects().catch(() => ({ items: [] as Subject[] })),
    ])
    qtypes.value = types.items
    subjects.value = subjectData.items
    await Promise.all([loadWorks(), loadAllWorks()])
    await Promise.all([loadQuestions(), loadUsers()])
  })

  watch(
    () => tab.value,
    (value) => {
      if (value === 'overview') void loadStats()
    },
  )

  return {
    auth,
    ui,
    tab,
    stats,
    qtypes,
    subjects,
    allWorks,
    worksPage,
    worksLoading,
    workSearch,
    workStatus,
    workPage,
    questionsPage,
    questionsLoading,
    questionSearch,
    questionWork,
    questionType,
    questionStatus,
    questionPage,
    usersPage,
    usersLoading,
    userSearch,
    userPage,
    workModal,
    workEditing,
    workSaving,
    workForm,
    workLevels,
    analyticsOverview,
    analyticsPage,
    analyticsLoading,
    analyticsSearch,
    analyticsDetail,
    analyticsDetailOpen,
    riskItems,
    riskLoading,
    riskScanning,
    riskLastMarked,
    questionModal,
    questionEditing,
    questionSaving,
    questionForm,
    confirmOpen,
    confirmText,
    confirmAction,
    tabs,
    tabTitle,
    loadStats,
    loadWorks,
    loadAllWorks,
    loadQuestions,
    loadUsers,
    debounceSearch,
    onWorkStatusChange,
    onQuestionFilterChange,
    changeWorkPage,
    changeQuestionPage,
    changeUserPage,
    switchTab,
    openWorkModal,
    onWorkSubjectChange,
    onWorkLevelChange,
    saveWork,
    loadAnalytics,
    loadRisk,
    scanRisk,
    openAnalyticsPlayer,
    closeAnalyticsDetail,
    openQuestionFromOverview,
    openQuestionModal,
    saveQuestion,
    askDelete,
    runDelete,
    deleteWork,
    deleteQuestion,
    updateUser,
    statusLabel,
  }
}
