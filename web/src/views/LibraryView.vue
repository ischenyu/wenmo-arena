<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { api } from '@/lib/api'
import { useUIStore } from '@/stores/ui'
import type { BookSummary, Question, Subject, Work } from '@/types'
import WorkCard from '@/components/WorkCard.vue'
import BaseModal from '@/components/BaseModal.vue'
import Pagination from '@/components/Pagination.vue'
import BaseSelect from '@/components/BaseSelect.vue'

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
</script>

<template>
  <div class="page library-page">
    <div class="container">
      <header class="library-head">
        <div class="head-copy">
          <span class="eyebrow">课本里的题</span>
          <h1>课本真题，<span>随便刷</span></h1>
          <p>从必修到选择性必修，诗词、文言、默写全都有。看看篇目和题型，答案只在实战揭晓。</p>
        </div>
        <div class="head-stats">
          <div>
            <b>{{ total }}</b><span>篇作品</span>
          </div>
          <div>
            <b>{{ books.length }}</b><span>个分册</span>
          </div>
          <div>
            <b>{{ qtypes.length }}</b><span>种题型</span>
          </div>
        </div>
      </header>

      <div class="filter-bar panel">
        <div class="search-box">
          <span class="search-icon">⌕</span>
          <input
            v-model="search"
            type="search"
            placeholder="搜索篇目、册次或简介…"
            @input="onSearchInput"
          />
          <button v-if="search" type="button" class="clear-search" @click="clearSearch">×</button>
        </div>
        <div class="subject-chips">
          <button
            type="button"
            class="book-chip"
            :class="{ active: !activeSubject }"
            @click="chooseSubject('')"
          >
            全部学科
          </button>
          <button
            v-for="subject in subjects"
            :key="subject.code"
            type="button"
            class="book-chip"
            :class="{ active: activeSubject === subject.code }"
            @click="chooseSubject(subject.code)"
          >
            {{ subject.name }}
          </button>
          <div v-if="currentSubject?.levels.length" class="library-level">
            <BaseSelect
              :model-value="maxLevel"
              :options="levelOptions"
              size="sm"
              aria-label="选择词汇级别"
              @update:model-value="chooseLevel"
            />
          </div>
        </div>
        <div class="book-chips">
          <button
            type="button"
            class="book-chip"
            :class="{ active: !activeBook }"
            @click="chooseBook('')"
          >
            全部分册
          </button>
          <button
            v-for="book in books"
            :key="book.book"
            type="button"
            class="book-chip"
            :class="{ active: activeBook === book.book }"
            @click="chooseBook(book.book)"
          >
            {{ book.book }}
            <small>{{ book.workCount }}</small>
          </button>
        </div>
      </div>

      <div v-if="loading" class="works-grid">
        <div v-for="n in 8" :key="n" class="skeleton-card" />
      </div>
      <div v-else-if="works.length" class="works-grid">
        <WorkCard
          v-for="(work, index) in works"
          :key="work.id"
          :work="work"
          :index="index"
          @select="openWork"
        />
      </div>
      <div v-else class="empty panel">
        <span class="empty-mark">题</span>
        <div>
          <strong>未找到符合条件的篇目</strong>
          <p>换个关键词，或切换分册试试。</p>
        </div>
        <button type="button" class="btn btn-sm" @click="resetFilters">重置筛选</button>
      </div>

      <Pagination :page="page" :page-size="pageSize" :total="total" @change="changePage" />

      <div class="qtype-cloud">
        <span class="cloud-label">题型一览</span>
        <span v-for="t in qtypes.slice(0, 18)" :key="t" class="qtype-tag">{{ t }}</span>
      </div>
    </div>

    <BaseModal
      :open="detailOpen"
      :title="detailWork?.title || '篇目详情'"
      width="760px"
      @close="detailOpen = false"
    >
      <div v-if="detailWork" class="work-detail">
        <div class="detail-meta">
          <span class="chip chip-gold">{{ detailWork.book || '未分册' }}</span>
          <span v-if="detailWork.unit" class="chip">{{ detailWork.unit }}</span>
          <span class="chip">{{ detailWork.questionCount }} 题</span>
          <span class="chip">难度 {{ detailWork.difficulty }}/3</span>
        </div>
        <p class="detail-desc">{{ detailWork.description || '课本篇目，题库内容持续整理中。' }}</p>
        <div class="no-answer-note">
          <span>注</span>
          此处仅展示题干与选项，不公开答案；进入对局后由服务端统一判分。
        </div>

        <div v-if="detailLoading" class="detail-loading"><span class="spinner" /> 正在查看…</div>
        <div v-else class="question-list">
          <article v-for="(q, index) in detailQuestions" :key="q.id" class="question-item">
            <div class="qi-head">
              <span class="qi-index">{{
                String((detailPage - 1) * 8 + index + 1).padStart(2, '0')
              }}</span>
              <span class="q-type">{{ q.qtype }}</span>
              <span class="qi-mode">{{ q.mode === 'input' ? '输入题' : '选择题' }}</span>
            </div>
            <p class="qi-text">{{ q.question }}</p>
            <div v-if="q.mode === 'choice'" class="qi-options">
              <span v-for="(opt, oi) in q.options" :key="oi">
                <b>{{ String.fromCharCode(65 + oi) }}</b>{{ opt }}
              </span>
            </div>
            <span v-else class="qi-input-hint">本题为输入作答，答案将在对局中校验。</span>
          </article>
          <div v-if="!detailQuestions.length" class="detail-empty">该篇目暂无公开题目。</div>
        </div>

        <div v-if="detailTotal > 8" class="detail-pager">
          <button
            type="button"
            :disabled="detailPage <= 1"
            @click="changeDetailPage(detailPage - 1)"
          >
            ← 上一页
          </button>
          <span>{{ detailPage }} / {{ Math.ceil(detailTotal / 8) }}</span>
          <button
            type="button"
            :disabled="detailPage >= Math.ceil(detailTotal / 8)"
            @click="changeDetailPage(detailPage + 1)"
          >
            下一页 →
          </button>
        </div>
      </div>
    </BaseModal>
  </div>
</template>

<style scoped>
.library-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 2rem;
  padding: 1.5rem 0 2.5rem;
  animation: rise-in 0.6s ease both;
}

.head-copy h1 {
  margin: 0.55rem 0 0.7rem;
  font-family: var(--font-display);
  font-size: clamp(2rem, 4.2vw, 3.4rem);
  font-weight: 600;
  letter-spacing: 0.04em;
}

.head-copy h1 span {
  color: var(--gold);
}

.head-copy p {
  max-width: 560px;
  margin: 0;
  color: var(--text-soft);
  font-size: 0.8rem;
  line-height: 1.8;
}

.head-stats {
  display: flex;
  gap: 1.8rem;
  padding-bottom: 0.4rem;
}

.head-stats div {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
}

.head-stats b {
  font-family: var(--font-display);
  font-size: 1.7rem;
  font-weight: 500;
  color: var(--gold-bright);
}

.head-stats span {
  color: var(--muted);
  font-size: 0.6rem;
}

.filter-bar {
  padding: 1rem;
  margin-bottom: 1.3rem;
  display: flex;
  flex-direction: column;
  gap: 0.8rem;
}

.search-box {
  position: relative;
  display: flex;
  align-items: center;
}

.search-icon {
  position: absolute;
  left: 0.9rem;
  color: var(--gold-dim);
  font-size: 1.1rem;
}

.search-box input {
  padding-left: 2.2rem;
  background: rgba(3, 7, 12, 0.35);
}

.clear-search {
  position: absolute;
  right: 0.8rem;
  color: var(--muted);
}

.book-chips,
.subject-chips {
  display: flex;
  align-items: center;
  gap: 0.4rem;
  flex-wrap: wrap;
}

.subject-chips {
  padding-bottom: 0.65rem;
  border-bottom: 1px solid var(--border);
}

.library-level {
  width: 180px;
  margin-left: auto;
}

.book-chip {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.34rem 0.7rem;
  border-radius: 999px;
  border: 1px solid var(--border);
  color: var(--muted);
  font-size: 0.66rem;
  transition: all 0.2s;
}

.book-chip small {
  color: var(--gold-dim);
  font-size: 0.54rem;
}

.book-chip:hover {
  border-color: var(--border-strong);
  color: var(--text-soft);
}

.book-chip.active {
  color: #161007;
  background: linear-gradient(135deg, #20bd95, #0b9474);
  border-color: transparent;
  font-weight: 700;
}

.book-chip.active small {
  color: rgba(22, 16, 7, 0.6);
}

.works-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0.9rem;
}

.skeleton-card {
  height: 200px;
  border-radius: var(--radius-md);
  background: linear-gradient(
    100deg,
    rgba(255, 255, 255, 0.025) 20%,
    rgba(255, 255, 255, 0.05) 40%,
    rgba(255, 255, 255, 0.025) 60%
  );
  background-size: 200% 100%;
  animation: shimmer 1.8s linear infinite;
}

.empty {
  flex-direction: row;
  text-align: left;
  padding: 2.2rem;
}

.empty strong {
  font-family: var(--font-display);
  font-size: 1.05rem;
  color: var(--text-soft);
}

.empty p {
  margin: 0.3rem 0 0;
  font-size: 0.7rem;
}

.qtype-cloud {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.45rem;
  margin-top: 2rem;
  padding-top: 1.2rem;
  border-top: 1px solid var(--border);
}

.cloud-label {
  color: var(--muted);
  font-size: 0.6rem;
  margin-right: 0.3rem;
}

.qtype-tag {
  padding: 0.2rem 0.45rem;
  border-radius: 4px;
  color: #7f9187;
  background: rgba(255, 255, 255, 0.02);
  font-size: 0.56rem;
}

.work-detail {
  display: flex;
  flex-direction: column;
}

.detail-meta {
  display: flex;
  gap: 0.4rem;
  flex-wrap: wrap;
}

.detail-desc {
  margin: 0.8rem 0;
  color: var(--text-soft);
  font-size: 0.74rem;
  line-height: 1.7;
}

.no-answer-note {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.55rem 0.7rem;
  border: 1px dashed var(--border);
  border-radius: 8px;
  color: var(--muted);
  font-size: 0.62rem;
}

.no-answer-note span {
  width: 19px;
  height: 19px;
  display: grid;
  place-items: center;
  border-radius: 4px;
  background: rgba(18, 163, 124, 0.1);
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.55rem;
}

.question-list {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
  margin-top: 1rem;
}

.question-item {
  padding: 0.8rem;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: rgba(5, 9, 16, 0.3);
}

.qi-head {
  display: flex;
  align-items: center;
  gap: 0.45rem;
}

.qi-index {
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.7rem;
}

.qi-mode {
  margin-left: auto;
  color: var(--muted);
  font-size: 0.54rem;
}

.qi-text {
  margin: 0.45rem 0;
  color: var(--paper);
  font-family: var(--font-display);
  font-size: 0.82rem;
  line-height: 1.7;
}

.qi-options {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0.3rem;
}

.qi-options span {
  color: var(--text-soft);
  font-size: 0.65rem;
  line-height: 1.5;
}

.qi-options b {
  color: var(--gold-dim);
  margin-right: 0.35rem;
  font-weight: 500;
}

.qi-input-hint {
  color: var(--muted);
  font-size: 0.6rem;
}

.detail-loading {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.5rem;
  padding: 2rem;
  color: var(--muted);
  font-size: 0.7rem;
}

.detail-empty {
  padding: 1.5rem;
  text-align: center;
  color: var(--muted);
  font-size: 0.7rem;
}

.detail-pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 1rem;
  margin-top: 1rem;
  color: var(--muted);
  font-size: 0.64rem;
}

.detail-pager button {
  color: var(--gold-dim);
  font-size: 0.65rem;
}

.detail-pager button:disabled {
  opacity: 0.3;
}

@media (max-width: 1050px) {
  .works-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 820px) {
  .library-head {
    align-items: flex-start;
    flex-direction: column;
    gap: 1rem;
  }

  .head-stats {
    gap: 1.4rem;
  }

  .works-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 520px) {
  .head-stats {
    width: 100%;
    justify-content: space-between;
  }

  .head-stats div {
    align-items: flex-start;
  }

  .works-grid {
    grid-template-columns: 1fr;
  }

  .qi-options {
    grid-template-columns: 1fr;
  }
}
</style>
