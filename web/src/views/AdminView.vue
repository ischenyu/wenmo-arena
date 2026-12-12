<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { api } from '@/lib/api'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import type { AdminStats, Page, Question, User, Work } from '@/types'
import BaseModal from '@/components/BaseModal.vue'
import Pagination from '@/components/Pagination.vue'

const auth = useAuthStore()
const ui = useUIStore()

type Tab = 'overview' | 'works' | 'questions' | 'users'
const tab = ref<Tab>('overview')
const stats = ref<AdminStats>({ users: 0, works: 0, questions: 0, matches: 0, activeToday: 0 })
const qtypes = ref<string[]>([])
const allWorks = ref<Work[]>([])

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
  book: string
  unit: string
  description: string
  difficulty: number
  status: 'published' | 'draft'
}>({
  title: '',
  book: '',
  unit: '',
  description: '',
  difficulty: 2,
  status: 'published',
})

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
    const all = await api.adminWorks({ page: 1, pageSize: 100, status: 'all' })
    allWorks.value = all.items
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
}

function openWorkModal(work?: Work) {
  workEditing.value = work || null
  workForm.title = work?.title || ''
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
  const [, types] = await Promise.all([
    loadStats(),
    api.questionTypes().catch(() => ({ items: [] as string[] })),
  ])
  qtypes.value = types.items
  await Promise.all([loadWorks(), loadAllWorks()])
  await Promise.all([loadQuestions(), loadUsers()])
})

watch(
  () => tab.value,
  (value) => {
    if (value === 'overview') void loadStats()
  },
)
</script>

<template>
  <div class="page admin-page">
    <div class="container">
      <header class="admin-head">
        <div>
          <span class="eyebrow">控制台</span>
          <h1>管理<span>后台</span></h1>
          <p>统一管理作品、题目与玩家账号。所有修改实时写入 PostgreSQL。</p>
        </div>
        <div class="admin-head-actions">
          <RouterLink to="/admin/announcements" class="btn btn-sm btn-ghost"
            >公告 / 安全</RouterLink
          >
          <span class="admin-badge">管理员模式</span>
        </div>
      </header>

      <div class="admin-layout">
        <aside class="admin-nav panel">
          <button
            v-for="item in tabs"
            :key="item.key"
            type="button"
            class="admin-tab"
            :class="{ active: tab === item.key }"
            @click="switchTab(item.key)"
          >
            <span>{{ item.label }}</span>
            <i>→</i>
          </button>
          <div class="nav-foot">
            <RouterLink to="/">← 返回游戏大厅</RouterLink>
            <span>v1.0 · PostgreSQL</span>
          </div>
        </aside>

        <main class="admin-main">
          <div class="admin-titlebar">
            <h2>{{ tabTitle }}</h2>
            <span class="muted">{{ new Date().toLocaleDateString('zh-CN') }}</span>
          </div>

          <template v-if="tab === 'overview'">
            <div class="stat-grid">
              <div class="stat-card panel">
                <b>{{ stats.users }}</b>
                <span>注册玩家</span>
                <small>今日活跃 {{ stats.activeToday }}</small>
              </div>
              <div class="stat-card panel">
                <b>{{ stats.works }}</b>
                <span>作品篇目</span>
                <small>含导入与自建</small>
              </div>
              <div class="stat-card panel">
                <b>{{ stats.questions }}</b>
                <span>题目总量</span>
                <small>选择 / 输入两种题型</small>
              </div>
              <div class="stat-card panel">
                <b>{{ stats.matches }}</b>
                <span>已完成对局</span>
                <small>成绩已持久化</small>
              </div>
            </div>

            <div class="overview-grid">
              <div class="quick-panel panel">
                <div class="panel-title"><span>快捷操作</span><small>常用</small></div>
                <button type="button" class="quick-row" @click="openWorkModal()">
                  <span class="quick-mark">＋</span>
                  <div><strong>新建作品</strong><small>创建一篇课内篇目或自建题组</small></div>
                  <i>→</i>
                </button>
                <button type="button" class="quick-row" @click="openQuestionFromOverview">
                  <span class="quick-mark">录</span>
                  <div>
                    <strong>录入题目</strong><small>选择题或输入题，立即加入对局题库</small>
                  </div>
                  <i>→</i>
                </button>
                <button type="button" class="quick-row" @click="switchTab('users')">
                  <span class="quick-mark">人</span>
                  <div><strong>用户管理</strong><small>调整角色与账号状态</small></div>
                  <i>→</i>
                </button>
              </div>

              <div class="schema-panel panel">
                <div class="panel-title"><span>数据说明</span><small>说明</small></div>
                <ul>
                  <li><span>作品指纹</span><b>sha1(title|book)</b></li>
                  <li><span>题目指纹</span><b>sha1(work_id|question)</b></li>
                  <li><span>答案安全</span><b>仅服务端持有</b></li>
                  <li><span>对局成绩</span><b>matches / match_players</b></li>
                  <li><span>语音链路</span><b>WebRTC → WS PCM 中转</b></li>
                </ul>
                <p>导入题目的指纹字段保持不变；自建题目在编辑题干时会同步更新指纹。</p>
              </div>
            </div>
          </template>

          <template v-else-if="tab === 'works'">
            <div class="toolbar panel">
              <input
                v-model="workSearch"
                type="search"
                placeholder="搜索作品标题…"
                @input="debounceSearch('works')"
              />
              <select v-model="workStatus" @change="onWorkStatusChange">
                <option value="all">全部状态</option>
                <option value="published">已发布</option>
                <option value="draft">草稿</option>
              </select>
              <button type="button" class="btn btn-sm" @click="openWorkModal()">＋ 新建作品</button>
            </div>

            <div class="data-table panel">
              <div class="data-head works-cols">
                <span>作品</span><span>分册</span><span>题量</span><span>难度</span><span>状态</span
                ><span>操作</span>
              </div>
              <div v-if="worksLoading" class="table-loading"><span class="spinner" /> 读取中…</div>
              <div v-for="work in worksPage.items" :key="work.id" class="data-row works-cols">
                <div class="work-cell">
                  <strong>{{ work.title }}</strong>
                  <small>#{{ work.id }} · {{ work.unit || '未分单元' }}</small>
                </div>
                <span class="muted">{{ work.book || '未分册' }}</span>
                <span class="gold">{{ work.questionCount }}</span>
                <span>{{ work.difficulty }} / 3</span>
                <span class="status-dot" :class="work.status">{{
                  work.status === 'published' ? '已发布' : '草稿'
                }}</span>
                <div class="row-actions">
                  <button type="button" @click="openWorkModal(work)">编辑</button>
                  <button type="button" class="danger" @click="deleteWork(work)">删除</button>
                </div>
              </div>
              <div v-if="!worksLoading && !worksPage.items.length" class="table-empty">
                没有符合条件的作品
              </div>
            </div>
            <Pagination
              :page="workPage"
              :page-size="10"
              :total="worksPage.total"
              @change="changeWorkPage"
            />
          </template>

          <template v-else-if="tab === 'questions'">
            <div class="toolbar panel wrap">
              <input
                v-model="questionSearch"
                type="search"
                placeholder="搜索题干 / 答案 / 作品…"
                @input="debounceSearch('questions')"
              />
              <select v-model="questionWork" @change="onQuestionFilterChange">
                <option :value="0">全部作品</option>
                <option v-for="work in allWorks" :key="work.id" :value="work.id">
                  {{ work.title }}
                </option>
              </select>
              <select v-model="questionType" @change="onQuestionFilterChange">
                <option value="">全部题型</option>
                <option v-for="t in qtypes" :key="t" :value="t">{{ t }}</option>
              </select>
              <select v-model="questionStatus" @change="onQuestionFilterChange">
                <option value="all">全部状态</option>
                <option value="published">已发布</option>
                <option value="draft">草稿</option>
              </select>
              <button type="button" class="btn btn-sm" @click="openQuestionModal()">
                ＋ 录入题目
              </button>
            </div>

            <div class="data-table panel">
              <div class="data-head question-cols">
                <span>题目</span><span>作品</span><span>题型</span><span>答案</span><span>状态</span
                ><span>操作</span>
              </div>
              <div v-if="questionsLoading" class="table-loading">
                <span class="spinner" /> 读取中…
              </div>
              <div v-for="q in questionsPage.items" :key="q.id" class="data-row question-cols">
                <div class="question-cell">
                  <strong>{{ q.question }}</strong>
                  <small
                    >#{{ q.id }} · {{ q.mode === 'choice' ? '选择题' : '输入题' }} · 难度
                    {{ q.difficulty }}</small
                  >
                </div>
                <span class="muted ellipsis">{{ q.workTitle }}</span>
                <span class="chip-mini">{{ q.qtype }}</span>
                <span class="answer-cell">
                  {{
                    q.mode === 'choice' && q.answerIndex !== undefined
                      ? String.fromCharCode(65 + q.answerIndex)
                      : q.answerText
                  }}
                </span>
                <span class="status-dot" :class="q.status">{{
                  q.status === 'published' ? '已发布' : '草稿'
                }}</span>
                <div class="row-actions">
                  <button type="button" @click="openQuestionModal(q)">编辑</button>
                  <button type="button" class="danger" @click="deleteQuestion(q)">删除</button>
                </div>
              </div>
              <div v-if="!questionsLoading && !questionsPage.items.length" class="table-empty">
                没有符合条件的题目
              </div>
            </div>
            <Pagination
              :page="questionPage"
              :page-size="12"
              :total="questionsPage.total"
              @change="changeQuestionPage"
            />
          </template>

          <template v-else>
            <div class="toolbar panel">
              <input
                v-model="userSearch"
                type="search"
                placeholder="搜索用户名或昵称…"
                @input="debounceSearch('users')"
              />
              <span class="toolbar-note">共 {{ usersPage.total }} 位玩家</span>
            </div>
            <div class="data-table panel">
              <div class="data-head user-cols">
                <span>玩家</span><span>角色</span><span>积分</span><span>对局</span><span>状态</span
                ><span>操作</span>
              </div>
              <div v-if="usersLoading" class="table-loading"><span class="spinner" /> 读取中…</div>
              <div v-for="user in usersPage.items" :key="user.id" class="data-row user-cols">
                <div class="user-cell">
                  <span class="user-initial">{{ user.nickname.slice(0, 1) }}</span>
                  <div>
                    <strong
                      >{{ user.nickname }} <em v-if="user.id === auth.user?.id">（我）</em></strong
                    >
                    <small
                      >@{{ user.username
                      }}<template v-if="user.ipLocation"> · {{ user.ipLocation }}</template
                      ><template v-if="user.email"> · {{ user.email }}</template></small
                    >
                  </div>
                </div>
                <select
                  :value="user.role"
                  :disabled="user.id === auth.user?.id"
                  @change="updateUser(user, { role: ($event.target as HTMLSelectElement).value })"
                >
                  <option value="player">玩家</option>
                  <option value="admin">管理员</option>
                </select>
                <span class="gold">{{ user.totalScore }}</span>
                <span>{{ user.gamesPlayed }}</span>
                <span
                  class="status-dot"
                  :class="user.status === 'disabled' ? 'draft' : 'published'"
                >
                  {{ statusLabel(user.status || 'active') }}
                </span>
                <div class="row-actions">
                  <button
                    v-if="user.id !== auth.user?.id"
                    type="button"
                    :class="{ danger: user.status !== 'disabled' }"
                    @click="
                      updateUser(user, {
                        status: user.status === 'disabled' ? 'active' : 'disabled',
                      })
                    "
                  >
                    {{ user.status === 'disabled' ? '启用' : '停用' }}
                  </button>
                  <span v-else class="muted">当前账号</span>
                </div>
              </div>
              <div v-if="!usersLoading && !usersPage.items.length" class="table-empty">
                没有找到玩家
              </div>
            </div>
            <Pagination
              :page="userPage"
              :page-size="12"
              :total="usersPage.total"
              @change="changeUserPage"
            />
          </template>
        </main>
      </div>
    </div>

    <BaseModal
      :open="workModal"
      :title="workEditing ? '编辑作品' : '新建作品'"
      width="560px"
      @close="workModal = false"
    >
      <div class="form-grid">
        <div class="field full">
          <label>作品标题</label>
          <input v-model="workForm.title" maxlength="120" placeholder="如：念奴娇·过洞庭" />
        </div>
        <div class="field">
          <label>所属册</label>
          <input v-model="workForm.book" placeholder="必修下册 / 选择性必修…" />
        </div>
        <div class="field">
          <label>所属单元</label>
          <input v-model="workForm.unit" placeholder="第二单元 / 古诗词诵读" />
        </div>
        <div class="field full">
          <label>简介</label>
          <textarea v-model="workForm.description" rows="3" placeholder="题型组成或篇目简介" />
        </div>
        <div class="field">
          <label>难度</label>
          <select v-model.number="workForm.difficulty">
            <option :value="1">浅易</option>
            <option :value="2">进阶</option>
            <option :value="3">高难</option>
          </select>
        </div>
        <div class="field">
          <label>状态</label>
          <select v-model="workForm.status">
            <option value="published">已发布</option>
            <option value="draft">草稿</option>
          </select>
        </div>
      </div>
      <template #footer>
        <button type="button" class="btn btn-ghost" @click="workModal = false">取消</button>
        <button type="button" class="btn" :disabled="workSaving" @click="saveWork">
          {{ workSaving ? '保存中…' : '保存作品' }}
        </button>
      </template>
    </BaseModal>

    <BaseModal
      :open="questionModal"
      :title="questionEditing ? '编辑题目' : '录入题目'"
      width="760px"
      @close="questionModal = false"
    >
      <div class="form-grid">
        <div class="field">
          <label>所属作品</label>
          <select v-model.number="questionForm.workId">
            <option v-for="work in allWorks" :key="work.id" :value="work.id">
              {{ work.title }}
            </option>
          </select>
        </div>
        <div class="field">
          <label>题型</label>
          <input v-model="questionForm.qtype" list="qtype-list" placeholder="如实词 / 情境默写" />
          <datalist id="qtype-list">
            <option v-for="t in qtypes" :key="t" :value="t" />
          </datalist>
        </div>
        <div class="field full">
          <label>题干</label>
          <textarea v-model="questionForm.question" rows="3" placeholder="请输入完整题干" />
        </div>
        <div class="field">
          <label>作答方式</label>
          <div class="mode-switch">
            <button
              type="button"
              :class="{ active: questionForm.mode === 'choice' }"
              @click="questionForm.mode = 'choice'"
            >
              选择题
            </button>
            <button
              type="button"
              :class="{ active: questionForm.mode === 'input' }"
              @click="questionForm.mode = 'input'"
            >
              输入题
            </button>
          </div>
        </div>
        <div class="field">
          <label>难度</label>
          <select v-model.number="questionForm.difficulty">
            <option :value="1">浅易</option>
            <option :value="2">进阶</option>
            <option :value="3">高难</option>
          </select>
        </div>

        <template v-if="questionForm.mode === 'choice'">
          <div
            v-for="(_, index) in questionForm.options"
            :key="index"
            class="field full option-field"
          >
            <label>
              <input v-model.number="questionForm.answerIndex" type="radio" :value="index" />
              选项 {{ String.fromCharCode(65 + index) }}
              <span v-if="questionForm.answerIndex === index" class="answer-tag">正确答案</span>
            </label>
            <input
              v-model="questionForm.options[index]"
              :placeholder="`选项 ${String.fromCharCode(65 + index)}`"
            />
          </div>
        </template>
        <template v-else>
          <div class="field full">
            <label>参考答案</label>
            <input v-model="questionForm.answerText" placeholder="服务端将忽略标点与空格进行比对" />
          </div>
          <div class="field full">
            <label>可接受的其他表达 <span class="hint">每行一个，或使用 | 分隔</span></label>
            <textarea
              v-model="questionForm.answerAccept"
              rows="2"
              placeholder="如：世态人情|做官的滋味"
            />
          </div>
        </template>

        <div class="field full">
          <label>解析</label>
          <textarea
            v-model="questionForm.explanation"
            rows="3"
            placeholder="可选：正确答案解析，将在揭晓时展示"
          />
        </div>
        <div class="field">
          <label>状态</label>
          <select v-model="questionForm.status">
            <option value="published">已发布</option>
            <option value="draft">草稿</option>
          </select>
        </div>
      </div>
      <template #footer>
        <button type="button" class="btn btn-ghost" @click="questionModal = false">取消</button>
        <button type="button" class="btn" :disabled="questionSaving" @click="saveQuestion">
          {{ questionSaving ? '保存中…' : '保存题目' }}
        </button>
      </template>
    </BaseModal>

    <BaseModal :open="confirmOpen" title="确认删除" width="420px" @close="confirmOpen = false">
      <p class="confirm-text">{{ confirmText }}</p>
      <template #footer>
        <button type="button" class="btn btn-ghost" @click="confirmOpen = false">取消</button>
        <button type="button" class="btn btn-danger" @click="runDelete">确认删除</button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
.admin-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1rem;
  padding: 1.4rem 0 2rem;
}

.admin-head h1 {
  margin: 0.5rem 0 0.4rem;
  font-family: var(--font-display);
  font-size: clamp(1.9rem, 3.5vw, 2.8rem);
  font-weight: 600;
  letter-spacing: 0.06em;
}

.admin-head h1 span {
  color: var(--gold);
}

.admin-head p {
  margin: 0;
  color: var(--muted);
  font-size: 0.72rem;
}

.admin-head-actions {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.admin-badge {
  padding: 0.4rem 0.8rem;
  border: 1px solid var(--border);
  border-radius: 999px;
  color: var(--gold);
  font-size: 0.62rem;
  letter-spacing: 0.08em;
  white-space: nowrap;
}

.admin-layout {
  display: grid;
  grid-template-columns: 220px minmax(0, 1fr);
  gap: 1rem;
  align-items: start;
}

.admin-nav {
  padding: 0.7rem;
  position: sticky;
  top: calc(var(--header-h) + 1rem);
}

.admin-tab {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  width: 100%;
  padding: 0.65rem 0.6rem;
  border-radius: 9px;
  color: var(--muted);
  font-size: 0.72rem;
  text-align: left;
  transition: all 0.2s;
}

.admin-tab:hover {
  background: rgba(255, 255, 255, 0.03);
  color: var(--text-soft);
}

.admin-tab.active {
  background: rgba(18, 163, 124, 0.09);
  color: var(--gold-bright);
}

.tab-mark {
  width: 24px;
  height: 24px;
  display: grid;
  place-items: center;
  border-radius: 6px;
  border: 1px solid var(--border);
  font-family: var(--font-display);
  font-size: 0.62rem;
  color: var(--gold);
}

.admin-tab i {
  margin-left: auto;
  font-style: normal;
  font-size: 0.62rem;
  opacity: 0.35;
}

.nav-foot {
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
  margin-top: 0.9rem;
  padding: 0.75rem 0.6rem 0.2rem;
  border-top: 1px solid var(--border);
  color: var(--muted);
  font-size: 0.56rem;
}

.nav-foot a {
  color: var(--gold-dim);
  font-size: 0.6rem;
}

.admin-main {
  min-width: 0;
}

.admin-titlebar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 0.8rem;
}

.admin-titlebar h2 {
  margin: 0;
  font-family: var(--font-display);
  font-size: 1.3rem;
  font-weight: 500;
  letter-spacing: 0.08em;
}

.admin-titlebar span {
  font-size: 0.6rem;
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0.8rem;
}

.stat-card {
  position: relative;
  padding: 1.1rem;
  overflow: hidden;
}

.stat-mark {
  position: absolute;
  right: 0.8rem;
  top: 0.6rem;
  font-family: var(--font-display);
  font-size: 2rem;
  color: rgba(18, 163, 124, 0.08);
}

.stat-card b {
  display: block;
  font-family: var(--font-display);
  font-size: 2rem;
  font-weight: 500;
  color: var(--gold-bright);
  line-height: 1.1;
}

.stat-card > span:not(.stat-mark) {
  display: block;
  margin-top: 0.2rem;
  color: var(--text-soft);
  font-size: 0.68rem;
}

.stat-card small {
  color: var(--muted);
  font-size: 0.55rem;
}

.overview-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0.8rem;
  margin-top: 0.8rem;
}

.quick-panel,
.schema-panel {
  padding: 1.1rem;
}

.panel-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 0.7rem;
  color: var(--text-soft);
  font-family: var(--font-display);
  font-size: 0.8rem;
}

.panel-title small {
  color: var(--muted);
  font-family: var(--font-body);
  font-size: 0.5rem;
  letter-spacing: 0.12em;
}

.quick-row {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  width: 100%;
  padding: 0.65rem 0.5rem;
  border-bottom: 1px solid rgba(18, 163, 124, 0.07);
  text-align: left;
  color: var(--text-soft);
  transition: all 0.2s;
}

.quick-row:last-child {
  border-bottom: none;
}

.quick-row:hover {
  background: rgba(18, 163, 124, 0.04);
}

.quick-mark {
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border-radius: 7px;
  background: rgba(18, 163, 124, 0.08);
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.66rem;
}

.quick-row > div {
  flex: 1;
}

.quick-row strong {
  display: block;
  font-size: 0.7rem;
  font-weight: 500;
}

.quick-row small {
  color: var(--muted);
  font-size: 0.55rem;
}

.quick-row i {
  font-style: normal;
  color: var(--muted);
  font-size: 0.7rem;
}

.schema-panel ul {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.schema-panel li {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
  color: var(--muted);
  font-size: 0.6rem;
}

.schema-panel li b {
  color: var(--text-soft);
  font-family: var(--font-display);
  font-size: 0.6rem;
  font-weight: 500;
}

.schema-panel p {
  margin: 0.7rem 0 0;
  padding-top: 0.7rem;
  border-top: 1px solid var(--border);
  color: var(--muted);
  font-size: 0.55rem;
  line-height: 1.7;
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.65rem;
  margin-bottom: 0.7rem;
}

.toolbar.wrap {
  flex-wrap: wrap;
}

.toolbar input {
  flex: 1;
  min-width: 180px;
  padding: 0.5rem 0.7rem;
  font-size: 0.7rem;
}

.toolbar select {
  width: auto;
  min-width: 110px;
  padding: 0.5rem 2rem 0.5rem 0.6rem;
  font-size: 0.68rem;
}

.toolbar-note {
  margin-left: auto;
  color: var(--muted);
  font-size: 0.6rem;
}

.data-table {
  overflow: hidden;
}

.data-head,
.data-row {
  display: grid;
  align-items: center;
  gap: 0.6rem;
  padding: 0.65rem 0.8rem;
}

.data-head {
  border-bottom: 1px solid var(--border);
  background: rgba(255, 255, 255, 0.015);
  color: var(--muted);
  font-size: 0.55rem;
  letter-spacing: 0.08em;
}

.data-row {
  border-bottom: 1px solid rgba(18, 163, 124, 0.05);
  font-size: 0.66rem;
  transition: background 0.18s;
}

.data-row:hover {
  background: rgba(255, 255, 255, 0.015);
}

.data-row:last-child {
  border-bottom: none;
}

.works-cols {
  grid-template-columns: minmax(0, 2.2fr) 1.1fr 0.55fr 0.55fr 0.7fr 0.9fr;
}

.question-cols {
  grid-template-columns: minmax(0, 2.5fr) 1.1fr 0.9fr 0.9fr 0.65fr 0.85fr;
}

.user-cols {
  grid-template-columns: minmax(0, 1.8fr) 0.8fr 0.6fr 0.5fr 0.7fr 0.9fr;
}

.work-cell,
.question-cell,
.user-cell {
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.work-cell,
.question-cell {
  flex-direction: column;
  align-items: flex-start;
  gap: 0.12rem;
}

.work-cell strong,
.question-cell strong {
  max-width: 100%;
  font-size: 0.68rem;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.work-cell small,
.question-cell small,
.user-cell small {
  color: var(--muted);
  font-size: 0.53rem;
}

.user-cell > div {
  display: flex;
  flex-direction: column;
}

.user-cell strong {
  font-size: 0.66rem;
  font-weight: 500;
}

.user-cell em {
  font-style: normal;
  color: var(--gold-dim);
  font-size: 0.54rem;
}

.user-initial {
  width: 28px;
  height: 28px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: linear-gradient(145deg, rgba(18, 163, 124, 0.18), rgba(60, 83, 100, 0.2));
  color: var(--paper);
  font-family: var(--font-display);
  font-size: 0.62rem;
}

.user-cols select {
  width: auto;
  padding: 0.3rem 1.7rem 0.3rem 0.45rem;
  font-size: 0.6rem;
}

.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chip-mini {
  width: fit-content;
  padding: 0.18rem 0.4rem;
  border-radius: 4px;
  background: rgba(18, 163, 124, 0.06);
  color: var(--gold-dim);
  font-size: 0.55rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.answer-cell {
  color: var(--jade);
  font-family: var(--font-display);
  font-size: 0.62rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.status-dot {
  width: fit-content;
  padding: 0.18rem 0.45rem;
  border-radius: 999px;
  font-size: 0.54rem;
}

.status-dot.published {
  color: var(--jade);
  background: rgba(105, 198, 164, 0.07);
}

.status-dot.draft {
  color: var(--muted);
  background: rgba(255, 255, 255, 0.035);
}

.row-actions {
  display: flex;
  gap: 0.3rem;
  justify-content: flex-end;
}

.row-actions button {
  padding: 0.2rem 0.35rem;
  color: var(--gold-dim);
  font-size: 0.58rem;
}

.row-actions button:hover {
  color: var(--gold-bright);
}

.row-actions button.danger:hover {
  color: #ffb3a7;
}

.table-loading,
.table-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.5rem;
  padding: 2.5rem;
  color: var(--muted);
  font-size: 0.66rem;
}

.mode-switch {
  display: flex;
  gap: 3px;
  padding: 3px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: rgba(3, 7, 12, 0.35);
}

.mode-switch button {
  flex: 1;
  padding: 0.4rem;
  border-radius: 5px;
  color: var(--muted);
  font-size: 0.65rem;
}

.mode-switch button.active {
  color: #17120a;
  background: linear-gradient(135deg, #20bd95, #0b9474);
  font-weight: 700;
}

.option-field label {
  display: flex;
  align-items: center;
  gap: 0.35rem;
  cursor: pointer;
}

.option-field label input[type='radio'] {
  width: 13px;
  height: 13px;
  accent-color: var(--gold);
}

.answer-tag {
  padding: 0.08rem 0.3rem;
  border-radius: 3px;
  background: rgba(105, 198, 164, 0.1);
  color: var(--jade);
  font-size: 0.5rem;
}

.confirm-text {
  margin: 0;
  color: var(--text-soft);
  font-size: 0.76rem;
  line-height: 1.8;
}

@media (max-width: 1080px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .works-cols {
    grid-template-columns: minmax(0, 2fr) 1fr 0.6fr 0.7fr 0.9fr;
  }

  .works-cols > :nth-child(4) {
    display: none;
  }

  .question-cols {
    grid-template-columns: minmax(0, 2.2fr) 1fr 0.9fr 0.65fr 0.85fr;
  }

  .question-cols > :nth-child(4) {
    display: none;
  }
}

@media (max-width: 860px) {
  .admin-layout {
    grid-template-columns: 1fr;
  }

  .admin-nav {
    position: static;
    display: flex;
    overflow-x: auto;
    gap: 0.3rem;
  }

  .admin-tab {
    white-space: nowrap;
    width: auto;
  }

  .admin-tab i,
  .nav-foot {
    display: none;
  }

  .overview-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 650px) {
  .admin-head {
    align-items: flex-start;
    flex-direction: column;
  }

  .data-head,
  .data-row {
    font-size: 0.6rem;
  }

  .works-cols {
    grid-template-columns: minmax(0, 1.6fr) 0.7fr 0.8fr;
  }

  .works-cols > :nth-child(2),
  .works-cols > :nth-child(4),
  .works-cols > :nth-child(5) {
    display: none;
  }

  .question-cols {
    grid-template-columns: minmax(0, 1.8fr) 0.8fr 0.8fr;
  }

  .question-cols > :nth-child(2),
  .question-cols > :nth-child(4),
  .question-cols > :nth-child(5) {
    display: none;
  }

  .user-cols {
    grid-template-columns: minmax(0, 1.5fr) 0.7fr 0.7fr;
  }

  .user-cols > :nth-child(3),
  .user-cols > :nth-child(4),
  .user-cols > :nth-child(5) {
    display: none;
  }

  .toolbar {
    flex-wrap: wrap;
  }
}
</style>
