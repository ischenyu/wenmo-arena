import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { api } from '@/api'
import { useUIStore } from '@/stores/ui'
import type { BookSummary, Question, Subject, Work } from '@/types'

export function useLibrary() {
  const route = useRoute()
  const ui = useUIStore()

  const works = ref<Work[]>([])
  const books = ref<BookSummary[]>([])
  const qtypes = ref<string[]>([])
  const subjects = ref<Subject[]>([])
  const activeSubject = ref('')
  const maxLevel = ref(0)
  const total = ref(0)
  const page = ref(1)
  const pageSize = 12
  const search = ref('')
  const activeBook = ref('')
  const loading = ref(true)
  const detailWork = ref<Work | null>(null)
  const detailQuestions = ref<Question[]>([])
  const detailTotal = ref(0)
  const detailPage = ref(1)
  const detailLoading = ref(false)
  const detailOpen = ref(false)
  let searchTimer: number | undefined

  const currentSubject = computed(() =>
    subjects.value.find((item) => item.code === activeSubject.value),
  )
  const levelOptions = computed(() => [
    { value: 0, label: '全部级别' },
    ...(currentSubject.value?.levels || []).map((level) => ({
      value: level.rank,
      label: level.name,
      hint: level.description,
    })),
  ])

  async function loadWorks() {
    loading.value = true
    try {
      const data = await api.works({
        page: page.value,
        pageSize,
        search: search.value.trim(),
        subject: activeSubject.value,
        maxLevel: maxLevel.value,
        book: activeBook.value,
      })
      works.value = data.items
      total.value = data.total
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '题库加载失败')
    } finally {
      loading.value = false
    }
  }

  async function loadMeta() {
    try {
      const [bookData, typeData] = await Promise.all([
        api.books(activeSubject.value, maxLevel.value),
        api.questionTypes(activeSubject.value),
      ])
      books.value = bookData.items
      qtypes.value = typeData.items
    } catch {
      /* ignore */
    }
  }

  function chooseSubject(code: string) {
    if (code === activeSubject.value) return
    activeSubject.value = code
    maxLevel.value = 0
    activeBook.value = ''
    page.value = 1
    void Promise.all([loadWorks(), loadMeta()])
  }

  function chooseLevel(value: string | number) {
    maxLevel.value = Number(value)
    activeBook.value = ''
    page.value = 1
    void Promise.all([loadWorks(), loadMeta()])
  }

  function changePage(next: number) {
    page.value = next
    void loadWorks()
    window.scrollTo({ top: 180, behavior: 'smooth' })
  }

  function chooseBook(book: string) {
    activeBook.value = activeBook.value === book ? '' : book
    page.value = 1
    void loadWorks()
  }

  function clearSearch() {
    search.value = ''
    onSearchInput()
  }

  function resetFilters() {
    search.value = ''
    activeBook.value = ''
    activeSubject.value = ''
    maxLevel.value = 0
    page.value = 1
    void Promise.all([loadWorks(), loadMeta()])
  }

  function onSearchInput() {
    if (searchTimer) clearTimeout(searchTimer)
    searchTimer = window.setTimeout(() => {
      page.value = 1
      void loadWorks()
    }, 350)
  }

  async function openWork(work: Work) {
    detailWork.value = work
    detailOpen.value = true
    detailPage.value = 1
    await loadQuestions()
  }

  async function loadQuestions() {
    if (!detailWork.value) return
    detailLoading.value = true
    try {
      const data = await api.publicQuestions(detailWork.value.id, detailPage.value, 8)
      detailQuestions.value = data.items
      detailTotal.value = data.total
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '题目加载失败')
    } finally {
      detailLoading.value = false
    }
  }

  function changeDetailPage(next: number) {
    detailPage.value = next
    void loadQuestions()
  }

  watch(
    () => route.query.work,
    (value) => {
      if (!value) return
      const id = Number(value)
      const found = works.value.find((w) => w.id === id)
      if (found) void openWork(found)
      else {
        api
          .work(id)
          .then((work) => openWork(work))
          .catch(() => undefined)
      }
    },
  )

  onMounted(async () => {
    try {
      const data = await api.subjects()
      subjects.value = data.items
    } catch {
      /* ignore */
    }
    await Promise.all([loadWorks(), loadMeta()])
    const workId = Number(route.query.work)
    if (workId) {
      const found = works.value.find((w) => w.id === workId)
      if (found) await openWork(found)
      else {
        try {
          const work = await api.work(workId)
          await openWork(work)
        } catch {
          /* ignore */
        }
      }
    }
  })

  return {
    route,
    ui,
    works,
    books,
    qtypes,
    subjects,
    activeSubject,
    maxLevel,
    total,
    page,
    pageSize,
    search,
    activeBook,
    loading,
    detailWork,
    detailQuestions,
    detailTotal,
    detailPage,
    detailLoading,
    detailOpen,
    currentSubject,
    levelOptions,
    loadWorks,
    loadMeta,
    chooseSubject,
    chooseLevel,
    changePage,
    chooseBook,
    clearSearch,
    resetFilters,
    onSearchInput,
    openWork,
    loadQuestions,
    changeDetailPage,
  }
}
