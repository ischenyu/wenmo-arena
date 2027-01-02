<script setup lang="ts">
import BaseModal from '@/components/common/BaseModal.vue'
import Pagination from '@/components/common/Pagination.vue'
import { useAdmin } from './composables/useAdmin'

const {
  auth,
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
  onWorkSubjectChange,
  onWorkLevelChange,
  questionModal,
  questionEditing,
  questionSaving,
  questionForm,
  confirmOpen,
  confirmText,
  tabs,
  tabTitle,
  debounceSearch,
  onWorkStatusChange,
  onQuestionFilterChange,
  changeWorkPage,
  changeQuestionPage,
  changeUserPage,
  switchTab,
  openWorkModal,
  saveWork,
  loadAnalytics,
  scanRisk,
  openAnalyticsPlayer,
  closeAnalyticsDetail,
  openQuestionFromOverview,
  openQuestionModal,
  saveQuestion,
  runDelete,
  deleteWork,
  deleteQuestion,
  updateUser,
  statusLabel,
} = useAdmin()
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
          <RouterLink to="/admin/logs" class="btn btn-sm btn-ghost">错误日志</RouterLink>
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

          <template v-else-if="tab === 'users'">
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

          <template v-else-if="tab === 'analytics'">
            <div class="stat-grid">
              <div class="stat-card panel">
                <b>{{ analyticsOverview.totalEvents }}</b>
                <span>累计行为</span>
                <small>今日 {{ analyticsOverview.todayEvents }}</small>
              </div>
              <div class="stat-card panel">
                <b>{{ analyticsOverview.activeUsers }}</b>
                <span>活跃玩家</span>
                <small>有行为记录</small>
              </div>
              <div class="stat-card panel">
                <b>{{ analyticsOverview.totalAnswers }}</b>
                <span>累计作答</span>
                <small>答对 {{ analyticsOverview.correctAnswers }}</small>
              </div>
              <div class="stat-card panel">
                <b>{{ analyticsOverview.totalPoints }}</b>
                <span>行为积分</span>
                <small>答题得分合计</small>
              </div>
            </div>

            <div class="toolbar panel">
              <input
                v-model="analyticsSearch"
                type="search"
                placeholder="搜索用户名或昵称…"
                @keyup.enter="loadAnalytics(1)"
              />
              <button type="button" class="btn btn-sm" :disabled="analyticsLoading" @click="loadAnalytics(1)">
                {{ analyticsLoading ? '读取中…' : '查询' }}
              </button>
              <span class="toolbar-note">共 {{ analyticsPage.total }} 位有记录的玩家</span>
            </div>

            <div class="data-table panel">
              <div class="data-head analytics-cols">
                <span>玩家</span><span>行为数</span><span>练习</span><span>面对面</span
                ><span>房间</span><span>答对 / 答错</span><span>积分</span><span>最近动作</span>
              </div>
              <div v-if="analyticsLoading" class="table-loading">
                <span class="spinner" /> 读取中…
              </div>
              <button
                v-for="item in analyticsPage.items"
                :key="item.userId"
                type="button"
                class="data-row analytics-cols analytics-row"
                @click="openAnalyticsPlayer(item.userId)"
              >
                <div class="user-cell">
                  <span class="user-initial">{{ item.nickname.slice(0, 1) }}</span>
                  <div>
                    <strong>{{ item.nickname }} <em v-if="item.isGuest">（访客）</em></strong>
                    <small>@{{ item.username }}</small>
                  </div>
                </div>
                <span>{{ item.events }}</span>
                <span>{{ item.practiceAnswers }}</span>
                <span>{{ item.faceAnswers }}</span>
                <span>{{ item.roomAnswers }}</span>
                <span>{{ item.correct }} / {{ item.wrong }}</span>
                <span class="gold">{{ item.points }}</span>
                <span class="muted">{{ item.lastEvent }}</span>
              </button>
              <div v-if="!analyticsLoading && !analyticsPage.items.length" class="table-empty">
                暂无行为记录
              </div>
            </div>
            <div class="detail-pager">
              <button type="button" :disabled="analyticsPage.page <= 1" @click="loadAnalytics(analyticsPage.page - 1)">
                ← 上一页
              </button>
              <span>第 {{ analyticsPage.page }} / {{ Math.max(1, Math.ceil(analyticsPage.total / analyticsPage.pageSize)) }} 页</span>
              <button
                type="button"
                :disabled="analyticsPage.page * analyticsPage.pageSize >= analyticsPage.total"
                @click="loadAnalytics(analyticsPage.page + 1)"
              >
                下一页 →
              </button>
            </div>
          </template>

          <template v-else-if="tab === 'risk'">
            <div class="toolbar panel">
              <span class="toolbar-note">
                随机作答检测：最近 10 局准确率 15%-35%，且平均耗时过快或快速错答比例高。仅记录标记，不自动封禁。
                <b v-if="riskLastMarked"> 本次扫描标记 {{ riskLastMarked }} 个账号</b>
              </span>
              <button type="button" class="btn btn-sm" :disabled="riskScanning" @click="scanRisk">
                {{ riskScanning ? '扫描中…' : '立即扫描' }}
              </button>
            </div>
            <div class="data-table panel">
              <div class="data-head risk-cols">
                <span>玩家</span><span>对局</span><span>正确 / 错误</span
                ><span>准确率</span><span>平均耗时</span><span>快错</span><span>标记时间</span>
              </div>
              <div v-if="riskLoading" class="table-loading"><span class="spinner" /> 读取中…</div>
              <div v-for="item in riskItems" :key="item.userId" class="data-row risk-cols">
                <div class="user-cell">
                  <span class="user-initial">{{ item.nickname.slice(0, 1) }}</span>
                  <div>
                    <strong>{{ item.nickname }}</strong>
                    <small>@{{ item.username }}</small>
                  </div>
                </div>
                <span>{{ item.games }}</span>
                <span>{{ item.correctCount }} / {{ item.wrongCount }}</span>
                <span class="gold">{{ item.accuracy }}%</span>
                <span>{{ (item.avgElapsedMs / 1000).toFixed(1) }}s</span>
                <span>{{ item.fastWrongCount }}</span>
                <span class="muted">{{ item.markedAt ? new Date(item.markedAt).toLocaleString('zh-CN') : '—' }}</span>
              </div>
              <div v-if="!riskLoading && !riskItems.length" class="table-empty">
                暂无被标记账号
              </div>
            </div>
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
          <label>学科</label>
          <select v-model="workForm.subject" @change="onWorkSubjectChange">
            <option v-for="item in subjects" :key="item.code" :value="item.code">
              {{ item.name }}
            </option>
          </select>
        </div>
        <div class="field">
          <label>级别</label>
          <select
            :value="workForm.levelRank"
            @change="onWorkLevelChange(Number(($event.target as HTMLSelectElement).value))"
          >
            <option :value="0">全部级别</option>
            <option v-for="level in workLevels" :key="level.rank" :value="level.rank">
              {{ level.name }}
            </option>
          </select>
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


    <BaseModal
      :open="analyticsDetailOpen"
      :title="analyticsDetail ? `${analyticsDetail.summary.nickname} 的行为记录` : '玩家行为'"
      width="820px"
      @close="closeAnalyticsDetail"
    >
      <template v-if="analyticsDetail">
        <div class="analytics-summary">
          <span>@{{ analyticsDetail.summary.username }}</span>
          <span>行为 {{ analyticsDetail.summary.events }}</span>
          <span>答对 {{ analyticsDetail.summary.correct }}</span>
          <span>积分 {{ analyticsDetail.summary.points }}</span>
        </div>
        <div class="analytics-timeline">
          <div v-for="event in analyticsDetail.timeline" :key="event.id" class="analytics-event">
            <span class="chip-mini">{{ event.eventType }}</span>
            <span v-if="event.subject">{{ event.subject }}</span>
            <span v-if="event.mode">{{ event.mode }}</span>
            <span v-if="event.correct !== undefined">{{ event.correct ? '正确' : '错误' }}</span>
            <b v-if="event.points">+{{ event.points }}</b>
            <small>{{ new Date(event.createdAt).toLocaleString('zh-CN') }}</small>
          </div>
          <div v-if="!analyticsDetail.timeline.length" class="table-empty">暂无行为记录</div>
        </div>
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

<style scoped src="../../styles/views/AdminView.css"></style>
