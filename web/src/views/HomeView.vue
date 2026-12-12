<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '@/lib/api'
import { useAuthStore } from '@/stores/auth'
import { useRoomStore } from '@/stores/room'
import { useSocketStore } from '@/lib/socket'
import { useAppStore } from '@/stores/app'
import { useUIStore } from '@/stores/ui'
import type { Announcement, LeaderboardEntry, MetaStats, Question, RoomConfig, Subject, Work } from '@/types'
import SealLogo from '@/components/SealLogo.vue'
import BaseModal from '@/components/BaseModal.vue'
import RoomSettingsForm from '@/components/RoomSettingsForm.vue'
import WorkCard from '@/components/WorkCard.vue'
import PlayerAvatar from '@/components/PlayerAvatar.vue'
import { sfx } from '@/lib/sfx'

const router = useRouter()
const auth = useAuthStore()
const room = useRoomStore()
const socket = useSocketStore()
const app = useAppStore()
const announcements = ref<Announcement[]>([])
const ui = useUIStore()

const meta = ref<MetaStats>({ works: 0, questions: 0, players: 0, matches: 0, online: 0 })
const works = ref<Work[]>([])
const leaderboard = ref<LeaderboardEntry[]>([])
const qtypes = ref<string[]>([])
const subjects = ref<Subject[]>([])
const loading = ref(true)
const createOpen = ref(false)
const creating = ref(false)
const quickLoading = ref(false)
const joinCode = ref('')
const pending = ref(false)
const sampleQuestion = ref<Question | null>(null)
let pendingTimer: number | undefined

const config = reactive<RoomConfig>({
  maxPlayers: 4,
  rounds: 8,
  secondsPerQuestion: 20,
  subject: 'chinese',
  maxLevel: 0,
  workIds: [],
  qtypes: [],
  difficulty: [],
})

const waitingRooms = computed(() => room.rooms.filter((r) => r.status === 'waiting'))
const playingRooms = computed(() => room.rooms.filter((r) => r.status === 'playing'))
const readyRooms = computed(() => waitingRooms.value.filter((r) => r.playerCount < r.maxPlayers))
const myRank = computed(() => leaderboard.value.findIndex((e) => e.userId === auth.user?.id) + 1)

function navigateIfRoomCreated() {
  watch(
    () => room.room?.code,
    (code) => {
      if (code && pending.value) {
        pending.value = false
        creating.value = false
        quickLoading.value = false
        if (pendingTimer) clearTimeout(pendingTimer)
        createOpen.value = false
        void router.push({ name: 'room', params: { code } })
      }
    },
    { immediate: true },
  )
}

function armPending() {
  pending.value = true
  if (pendingTimer) clearTimeout(pendingTimer)
  pendingTimer = window.setTimeout(() => {
    pending.value = false
    creating.value = false
    quickLoading.value = false
    ui.error('进入房间超时，请检查网络连接')
  }, 12000)
}

function quickMatch() {
  sfx.click()
  if (!app.realtimeEnabled) {
    ui.warning('当前部署未启用在线房间，可以先玩练习或面对面 PK')
    return
  }
  if (!socket.isOpen) {
    ui.error('实时连接尚未就绪，请稍候')
    return
  }
  quickLoading.value = true
  armPending()
  if (!room.quickMatch()) {
    quickLoading.value = false
    pending.value = false
  }
}

function joinRoom(code = joinCode.value) {
  if (!app.realtimeEnabled) {
    ui.warning('当前部署未启用在线房间，可以先玩练习或面对面 PK')
    return
  }
  const clean = code.toUpperCase().trim()
  if (clean.length < 4) {
    ui.warning('请输入完整的房间号')
    return
  }
  sfx.click()
  armPending()
  room.joinRoom(clean)
}

function joinRoomCard(code: string) {
  joinCode.value = code
  joinRoom(code)
}

function openCreate() {
  if (!app.realtimeEnabled) {
    ui.warning('当前部署未启用在线房间，可以先玩练习或面对面 PK')
    return
  }
  createOpen.value = true
  creating.value = false
}

function createRoom() {
  if (!app.realtimeEnabled) return
  sfx.start()
  creating.value = true
  armPending()
  if (!room.createRoom(config)) {
    creating.value = false
    pending.value = false
  }
}

function openWork(work: Work) {
  void router.push({ name: 'library', query: { work: work.id } })
}

function refreshRooms() {
  room.requestRoomList()
  sfx.click()
}

onMounted(async () => {
  navigateIfRoomCreated()
  await app.load()
  if (app.realtimeEnabled) room.requestRoomList()
  api
    .announcements()
    .then((data) => (announcements.value = data.items))
    .catch(() => undefined)
  try {
    const [metaData, workData, board, types, subjectData] = await Promise.all([
      api.meta(),
      api.works({ pageSize: 100 }),
      api.leaderboard(6),
      api.questionTypes(),
      api.subjects(),
    ])
    meta.value = metaData
    works.value = workData.items
    leaderboard.value = board.items
    qtypes.value = types.items
    subjects.value = subjectData.items
    const featured = workData.items.find((w) => w.questionCount > 0) || workData.items[0]
    if (featured) {
      const detail = await api.publicQuestions(featured.id, 1, 1)
      sampleQuestion.value = detail.items[0] || null
    }
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '大厅数据加载失败')
  } finally {
    loading.value = false
  }
})

watch(
  () => room.online,
  (online) => {
    if (online) meta.value.online = online
  },
)
</script>

<template>
  <div class="page home-page">
    <div class="container">
      <aside v-if="announcements.length" class="announcement-strip">
        <span class="announcement-mark">公告</span>
        <div class="announcement-list">
          <div v-for="item in announcements.slice(0, 3)" :key="item.id">
            <strong>{{ item.title }}</strong>
            <p>{{ item.content }}</p>
          </div>
        </div>
      </aside>

      <section class="hero">
        <div class="hero-copy">
          <div class="hero-kicker">
            <span class="eyebrow">在线语文答题</span>
            <span class="live-chip"><i />{{ meta.online || room.online || 0 }} 人在线</span>
          </div>
          <h1 class="hero-title">
            <span class="line">和朋友一起</span>
            <span class="line accent">答语文！</span>
          </h1>
          <p class="hero-lead">
            诗词、文言、默写、文化常识，全都能玩。<br class="desktop-only" />
            和朋友开个房间，限时答题，看看谁才是语文课代表。
          </p>
          <div class="hero-actions">
            <button
              type="button"
              class="btn btn-lg"
              :disabled="quickLoading || !app.realtimeEnabled"
              @click="quickMatch"
            >
              <span v-if="quickLoading" class="spinner" />
              <span v-else class="cta-glyph">⚡</span>
              {{ quickLoading ? '正在匹配…' : '快速匹配' }}
            </button>
            <button
              type="button"
              class="btn btn-ghost btn-lg"
              :disabled="!app.realtimeEnabled"
              @click="openCreate"
            >
              <span class="cta-glyph">＋</span> 创建房间
            </button>
          </div>
          <div class="hero-meta">
            <div>
              <b>{{ meta.questions.toLocaleString() }}</b
              ><span>道题目</span>
            </div>
            <i />
            <div>
              <b>{{ meta.works }}</b
              ><span>篇课文</span>
            </div>
            <i />
            <div>
              <b>{{ meta.matches }}</b
              ><span>场对局</span>
            </div>
            <i />
            <div>
              <b>{{ meta.players }}</b
              ><span>位玩家</span>
            </div>
          </div>
        </div>

        <div class="hero-side">
          <div class="join-card panel">
            <div class="join-head">
              <div>
                <span class="eyebrow">加入房间</span>
                <h2>输入房间号</h2>
              </div>
              <SealLogo :size="46" :show-text="false" />
            </div>
            <p>朋友发来房间号？填进去就能一起玩。</p>
            <form class="join-form" @submit.prevent="joinRoom()">
              <input
                v-model="joinCode"
                class="code-input"
                maxlength="6"
                placeholder="输入房间号"
                aria-label="房间号"
                @input="joinCode = joinCode.toUpperCase()"
              />
              <button type="submit" class="btn" :disabled="pending || !app.realtimeEnabled">
                加入
              </button>
            </form>

            <div class="join-stats">
              <div>
                <span>等待中</span>
                <b>{{ waitingRooms.length }}<small> 个</small></b>
              </div>
              <div>
                <span>对局中</span>
                <b>{{ playingRooms.length }}<small> 个</small></b>
              </div>
              <div>
                <span>我的排名</span>
                <b>{{ myRank ? `#${myRank}` : '—' }}</b>
              </div>
            </div>

            <div v-if="sampleQuestion" class="question-teaser">
              <span class="teaser-label">今日一题 · {{ sampleQuestion.workTitle }}</span>
              <p>{{ sampleQuestion.question }}</p>
              <span class="teaser-type">{{ sampleQuestion.qtype }}</span>
            </div>
          </div>
          <div class="hero-verse">
            <span>答对很快乐</span>
            <i />
            <span>答错也好玩</span>
          </div>
        </div>
      </section>

      <div v-if="!app.realtimeEnabled" class="deploy-banner">
        <span class="deploy-badge">VERCEL</span>
        <div>
          <strong>当前是在线预览模式</strong>
          <p>单人练习、面对面 PK 和题库都能用；在线房间和语音需要连接独立的 Go 服务。</p>
        </div>
        <RouterLink to="/practice" class="btn btn-sm">去练习</RouterLink>
      </div>

      <section class="modes-grid">
        <RouterLink to="/practice" class="mode-card practice">
          <span class="mode-icon">练</span>
          <div>
            <span class="mode-kicker">随时开练</span>
            <h2>单人练习</h2>
            <p>自己刷题，提交后马上看答案和解析，不影响排行榜。</p>
          </div>
          <span class="mode-arrow">去练习 →</span>
        </RouterLink>
        <RouterLink to="/face-to-face" class="mode-card face">
          <span class="mode-icon">PK</span>
          <div>
            <span class="mode-kicker">同屏对战</span>
            <h2>面对面 PK</h2>
            <p>两个人、一块大屏，左右同时答题，看看谁更快更准。</p>
          </div>
          <span class="mode-arrow">开一局 →</span>
        </RouterLink>
      </section>

      <section class="hall-grid">
        <div class="rooms-panel panel">
          <div class="section-head">
            <div>
              <span class="eyebrow">房间列表</span>
              <h2>一起玩的房间</h2>
              <p>挑一个房间加入，或者自己开一个。</p>
            </div>
            <div class="head-actions">
              <button type="button" class="icon-btn" title="刷新房间" @click="refreshRooms">
                <span :class="{ spin: !socket.isOpen }">↻</span>
              </button>
              <button
                type="button"
                class="btn btn-sm btn-ghost"
                :disabled="!app.realtimeEnabled"
                @click="openCreate"
              >
                开房间
              </button>
            </div>
          </div>

          <div v-if="readyRooms.length" class="room-list">
            <div
              v-for="(r, index) in readyRooms"
              :key="r.code"
              class="room-row"
              :style="{ '--i': index }"
            >
              <div class="room-code">
                <span>{{ r.code.slice(0, 3) }}</span
                ><span>{{ r.code.slice(3) }}</span>
              </div>
              <div class="room-info">
                <strong>{{ r.hostName }} 的房间</strong>
                <small>{{ r.rounds }} 题 · {{ r.playerCount }}/{{ r.maxPlayers }} 人</small>
              </div>
              <div class="room-seats">
                <i v-for="n in r.maxPlayers" :key="n" :class="{ filled: n <= r.playerCount }" />
              </div>
              <button type="button" class="btn btn-sm rm-join" @click="joinRoomCard(r.code)">
                {{ r.playerCount >= r.maxPlayers ? '已满' : '加入' }}
              </button>
            </div>
          </div>

          <div v-else class="empty rooms-empty">
            <span class="empty-mark">房</span>
            <div>
              <strong>还没有人开房间</strong>
              <p>你可以先开一个，等朋友进来。</p>
            </div>
            <button type="button" class="btn btn-sm" @click="openCreate">创建房间</button>
          </div>

          <div v-if="playingRooms.length" class="playing-strip">
            <span class="strip-label">正在进行</span>
            <div class="playing-chips">
              <span v-for="r in playingRooms.slice(0, 5)" :key="r.code" class="playing-chip">
                {{ r.code }} · {{ r.playerCount }}人
              </span>
            </div>
          </div>
        </div>

        <aside class="leader-side panel">
          <div class="section-head small">
            <div>
              <span class="eyebrow">答题高手</span>
              <h2>排行榜</h2>
            </div>
            <RouterLink to="/leaderboard" class="more-link">全部 →</RouterLink>
          </div>

          <div v-if="leaderboard.length" class="leader-list">
            <RouterLink
              v-for="entry in leaderboard"
              :key="entry.userId"
              to="/leaderboard"
              class="leader-row"
              :class="{ self: entry.userId === auth.user?.id }"
            >
              <span class="rank" :class="`r${entry.rank}`">{{
                String(entry.rank).padStart(2, '0')
              }}</span>
              <PlayerAvatar
                :id="entry.userId"
                :nickname="entry.nickname"
                :size="34"
                :ring="false"
              />
              <span class="leader-name">{{ entry.nickname }}</span>
              <b>{{ entry.totalScore }}</b>
            </RouterLink>
          </div>
          <div v-else class="empty small-empty">
            <span class="empty-mark">榜</span>
            <p>还没有人上榜，快来完成第一局。</p>
          </div>

          <div class="leader-foot">
            <span>积分来自每场对局</span>
            <RouterLink to="/profile">查看我的战绩 →</RouterLink>
          </div>
        </aside>
      </section>

      <section class="works-section">
        <div class="section-head">
          <div>
            <span class="eyebrow">课本里的题</span>
            <h2>题库</h2>
            <p>从课本到真题，按篇目随便逛。</p>
          </div>
          <RouterLink to="/library" class="more-link">查看全部 →</RouterLink>
        </div>

        <div v-if="loading" class="works-grid">
          <div v-for="n in 4" :key="n" class="skeleton-card" />
        </div>
        <div v-else class="works-grid">
          <WorkCard
            v-for="(work, index) in works.slice(0, 4)"
            :key="work.id"
            :work="work"
            :index="index"
            @select="openWork"
          />
        </div>
      </section>

      <footer class="home-foot">
        <span>语文大比拼 · 一起答题</span>
        <p>今天，也要开心答题呀。</p>
        <span>语音直连 / 服务器中继 已就绪</span>
      </footer>
    </div>

    <BaseModal :open="createOpen" title="创建房间" width="640px" @close="createOpen = false">
      <p class="modal-desc">选好人数、题量和范围，等朋友进来。</p>
      <RoomSettingsForm
        v-model="config"
        :min-players="2"
        :max-players="6"
        :works="works"
        :qtypes="qtypes"
        :subjects="subjects"
      />
      <template #footer>
        <button type="button" class="btn btn-ghost" @click="createOpen = false">取消</button>
        <button type="button" class="btn" :disabled="creating" @click="createRoom">
          <span v-if="creating" class="spinner" />
          {{ creating ? '创建中…' : '创建房间' }}
        </button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
.home-page {
  padding-top: calc(var(--header-h) + 2.2rem);
}

.announcement-strip {
  display: flex;
  align-items: flex-start;
  gap: 0.7rem;
  margin: 0.2rem 0 0.8rem;
  padding: 0.7rem 0.85rem;
  border: 1px solid rgba(32, 189, 149, 0.22);
  border-radius: 12px;
  background: #f2fcf7;
}

.announcement-mark {
  flex: none;
  padding: 0.2rem 0.5rem;
  border-radius: 5px;
  background: #dff7eb;
  color: #087f63;
  font-size: 0.55rem;
  font-weight: 800;
}

.announcement-list {
  display: flex;
  flex-direction: column;
  gap: 0.3rem;
  min-width: 0;
}

.announcement-list strong {
  display: block;
  color: #24523f;
  font-size: 0.68rem;
}

.announcement-list p {
  margin: 0.08rem 0 0;
  color: #5f7d6c;
  font-size: 0.62rem;
  line-height: 1.5;
  white-space: pre-line;
}

.hero {
  position: relative;
  display: grid;
  grid-template-columns: minmax(0, 1.25fr) minmax(340px, 0.75fr);
  gap: clamp(2rem, 5vw, 5rem);
  align-items: center;
  min-height: 480px;
  padding: 1rem 0 3.5rem;
}

.hero-copy {
  animation: rise-in 0.8s cubic-bezier(0.2, 0.8, 0.3, 1) both;
}

.hero-kicker {
  display: flex;
  align-items: center;
  gap: 1rem;
  flex-wrap: wrap;
}

.live-chip {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.22rem 0.58rem;
  border-radius: 999px;
  color: var(--jade);
  border: 1px solid rgba(105, 198, 164, 0.22);
  background: rgba(105, 198, 164, 0.06);
  font-size: 0.62rem;
}

.live-chip i {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--jade);
  box-shadow: 0 0 7px var(--jade);
  animation: pulse-glow 1.6s infinite;
}

.hero-title {
  margin: 1rem 0 0;
  font-family: var(--font-display);
  font-size: clamp(3rem, 6.8vw, 5.7rem);
  font-weight: 600;
  line-height: 1.12;
  letter-spacing: 0.08em;
}

.hero-title .line {
  display: block;
}

.hero-title .accent {
  background: linear-gradient(100deg, #7fe6c6, #12a37c 58%, #087f63);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
  padding-left: clamp(0.8rem, 4vw, 3.4rem);
}

.hero-title .accent::after {
  content: '';
  display: inline-block;
  width: clamp(40px, 8vw, 100px);
  height: 1px;
  margin-left: 1.2rem;
  vertical-align: middle;
  background: linear-gradient(90deg, var(--gold), transparent);
}

.hero-lead {
  margin: 1.4rem 0 0;
  color: var(--text-soft);
  font-size: 0.9rem;
  line-height: 1.95;
  letter-spacing: 0.06em;
}

.hero-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.8rem;
  margin-top: 2rem;
}

.cta-glyph {
  font-size: 0.9rem;
}

.hero-meta {
  display: flex;
  align-items: center;
  gap: 1.35rem;
  margin-top: 2.4rem;
}

.hero-meta div {
  display: flex;
  align-items: baseline;
  gap: 0.4rem;
}

.hero-meta b {
  font-family: var(--font-display);
  font-size: 1.15rem;
  font-weight: 500;
  color: var(--gold-bright);
}

.hero-meta span {
  color: var(--muted);
  font-size: 0.62rem;
}

.hero-meta i {
  width: 1px;
  height: 14px;
  background: var(--border);
}

.hero-side {
  position: relative;
  animation: rise-in 0.8s 0.15s cubic-bezier(0.2, 0.8, 0.3, 1) both;
}

.deploy-banner {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  margin: 0.2rem 0 1rem;
  padding: 0.75rem 0.9rem;
  border: 1px solid rgba(255, 179, 100, 0.26);
  border-radius: 14px;
  background: #fffaf0;
}

.deploy-badge {
  flex: none;
  padding: 0.22rem 0.48rem;
  border-radius: 5px;
  background: #fff0d8;
  color: #b47a13;
  font-size: 0.52rem;
  font-weight: 800;
  letter-spacing: 0.08em;
}

.deploy-banner > div {
  flex: 1;
}

.deploy-banner strong {
  display: block;
  color: #5b4b2c;
  font-size: 0.7rem;
}

.deploy-banner p {
  margin: 0.16rem 0 0;
  color: #927b54;
  font-size: 0.62rem;
}

.modes-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0.9rem;
  margin: 0.4rem 0 1.2rem;
}

.mode-card {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 0.85rem;
  padding: 1.2rem;
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  background: #ffffff;
  box-shadow: var(--shadow-md);
  color: var(--text);
  overflow: hidden;
  transition:
    transform 0.25s ease,
    box-shadow 0.25s ease,
    border-color 0.25s ease;
}

.mode-card::after {
  content: '';
  position: absolute;
  width: 150px;
  height: 150px;
  right: -45px;
  bottom: -60px;
  border-radius: 50%;
  background: rgba(32, 189, 149, 0.08);
}

.mode-card.face::after {
  background: rgba(255, 146, 104, 0.1);
}

.mode-card:hover {
  transform: translateY(-3px);
  border-color: rgba(18, 163, 124, 0.3);
  box-shadow: 0 18px 42px rgba(35, 80, 55, 0.12);
}

.mode-icon {
  flex: none;
  width: 42px;
  height: 42px;
  display: grid;
  place-items: center;
  border-radius: 13px;
  background: #eaf9f2;
  color: #0f9d79;
  font-size: 0.82rem;
  font-weight: 800;
}

.mode-card.face .mode-icon {
  background: #fff2e8;
  color: #d8753f;
  font-size: 0.7rem;
}

.mode-card > div {
  flex: 1;
}

.mode-kicker {
  color: var(--muted);
  font-size: 0.5rem;
  font-weight: 700;
  letter-spacing: 0.1em;
}

.mode-card h2 {
  margin: 0.2rem 0 0.3rem;
  font-size: 1.02rem;
  font-weight: 800;
}

.mode-card p {
  margin: 0;
  color: var(--muted);
  font-size: 0.67rem;
  line-height: 1.65;
}

.mode-arrow {
  position: relative;
  z-index: 1;
  align-self: flex-end;
  color: #0f9d79;
  font-size: 0.63rem;
  font-weight: 700;
  white-space: nowrap;
}

.mode-card.face .mode-arrow {
  color: #d8753f;
}

.join-card {
  position: relative;
  padding: 1.65rem;
  background:
    radial-gradient(circle at 100% 0%, rgba(18, 163, 124, 0.1), transparent 45%),
    linear-gradient(155deg, rgba(26, 37, 57, 0.78), rgba(8, 13, 22, 0.85));
}

.join-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
}

.join-head h2 {
  margin: 0.25rem 0 0;
  font-family: var(--font-display);
  font-size: 1.5rem;
  font-weight: 600;
  letter-spacing: 0.1em;
}

.join-card > p {
  margin: 0.7rem 0 1rem;
  color: var(--muted);
  font-size: 0.72rem;
  line-height: 1.6;
}

.join-form {
  display: flex;
  gap: 0.5rem;
}

.code-input {
  flex: 1;
  min-width: 0;
  font-family: var(--font-display);
  font-size: 1.15rem;
  letter-spacing: 0.32em;
  text-transform: uppercase;
  padding: 0.62rem 0.9rem;
  text-align: center;
}

.join-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 0.5rem;
  margin-top: 1.1rem;
  padding-top: 1rem;
  border-top: 1px solid var(--border);
}

.join-stats div {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
}

.join-stats span {
  color: var(--muted);
  font-size: 0.6rem;
}

.join-stats b {
  font-family: var(--font-display);
  font-size: 1.15rem;
  font-weight: 500;
  color: var(--paper);
}

.join-stats small {
  color: var(--muted);
  font-size: 0.55rem;
}

.question-teaser {
  margin-top: 1rem;
  padding: 0.8rem;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: rgba(3, 7, 12, 0.35);
}

.teaser-label {
  display: flex;
  justify-content: space-between;
  color: var(--gold);
  font-size: 0.58rem;
  letter-spacing: 0.08em;
}

.question-teaser p {
  margin: 0.45rem 0 0.55rem;
  color: var(--text-soft);
  font-family: var(--font-display);
  font-size: 0.75rem;
  line-height: 1.6;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.teaser-type {
  color: var(--muted);
  font-size: 0.55rem;
}

.hero-verse {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.7rem;
  margin-top: 1.2rem;
  color: rgba(18, 163, 124, 0.42);
  font-family: var(--font-display);
  font-size: 0.66rem;
  letter-spacing: 0.18em;
}

.hero-verse i {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--gold-dim);
}

.hall-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.65fr) minmax(300px, 0.75fr);
  gap: 1.2rem;
  margin-top: 1rem;
}

.rooms-panel,
.leader-side {
  padding: 1.5rem;
}

.section-head.small {
  margin-bottom: 1rem;
}

.head-actions {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.spin {
  animation: spin 1s linear infinite;
}

.room-list {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.room-row {
  display: flex;
  align-items: center;
  gap: 1rem;
  padding: 0.72rem 0.8rem;
  border: 1px solid transparent;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.018);
  transition: all 0.22s ease;
  animation: rise-in 0.4s calc(var(--i) * 0.05s) both;
}

.room-row:hover {
  border-color: var(--border);
  background: rgba(18, 163, 124, 0.035);
  transform: translateX(3px);
}

.room-code {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  width: 52px;
  height: 45px;
  border: 1px solid var(--border-strong);
  border-radius: 8px;
  background: rgba(3, 7, 12, 0.45);
  font-family: var(--font-display);
  font-size: 0.66rem;
  line-height: 1.3;
  letter-spacing: 0.14em;
  color: var(--gold);
}

.room-info {
  flex: 1;
  min-width: 0;
}

.room-info strong {
  display: block;
  font-size: 0.8rem;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.room-info small {
  color: var(--muted);
  font-size: 0.62rem;
}

.room-seats {
  display: flex;
  gap: 3px;
}

.room-seats i {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.1);
}

.room-seats i.filled {
  background: var(--jade);
  box-shadow: 0 0 5px rgba(105, 198, 164, 0.5);
}

.rm-join {
  min-width: 66px;
}

.rooms-empty {
  flex-direction: row;
  justify-content: flex-start;
  text-align: left;
  padding: 1.5rem 0.5rem;
}

.rooms-empty .empty-mark {
  font-size: 2rem;
}

.rooms-empty strong {
  display: block;
  color: var(--text-soft);
  font-family: var(--font-display);
  font-size: 0.9rem;
}

.rooms-empty p {
  margin: 0.25rem 0 0;
  font-size: 0.67rem;
}

.playing-strip {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  margin-top: 1rem;
  padding-top: 0.9rem;
  border-top: 1px solid var(--border);
}

.strip-label {
  color: var(--muted);
  font-size: 0.6rem;
  white-space: nowrap;
}

.playing-chips {
  display: flex;
  gap: 0.35rem;
  flex-wrap: wrap;
}

.playing-chip {
  padding: 0.22rem 0.48rem;
  border-radius: 5px;
  background: rgba(18, 163, 124, 0.06);
  color: var(--gold-dim);
  font-size: 0.58rem;
}

.leader-list {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.leader-row {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.46rem 0.4rem;
  border-radius: 8px;
  color: var(--text-soft);
  transition: background 0.2s;
}

.leader-row:hover {
  background: rgba(255, 255, 255, 0.028);
}

.leader-row.self {
  background: rgba(18, 163, 124, 0.06);
}

.rank {
  width: 24px;
  color: var(--muted);
  font-family: var(--font-display);
  font-size: 0.65rem;
}

.rank.r1 {
  color: var(--gold-bright);
}

.rank.r2 {
  color: #bdc5d1;
}

.rank.r3 {
  color: #c28d68;
}

.leader-name {
  flex: 1;
  font-size: 0.73rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.leader-row b {
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.78rem;
  font-weight: 500;
}

.leader-foot {
  display: flex;
  justify-content: space-between;
  gap: 0.5rem;
  margin-top: 0.9rem;
  padding-top: 0.8rem;
  border-top: 1px solid var(--border);
  color: var(--muted);
  font-size: 0.58rem;
}

.leader-foot a {
  color: var(--gold-dim);
}

.small-empty {
  padding: 1.5rem 0.5rem;
}

.small-empty .empty-mark {
  font-size: 1.8rem;
}

.small-empty p {
  font-size: 0.65rem;
}

.works-section {
  margin-top: 4rem;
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
    rgba(255, 255, 255, 0.055) 40%,
    rgba(255, 255, 255, 0.025) 60%
  );
  background-size: 200% 100%;
  animation: shimmer 1.8s linear infinite;
}

.more-link {
  color: var(--gold-dim);
  font-size: 0.68rem;
  letter-spacing: 0.06em;
  white-space: nowrap;
}

.more-link:hover {
  color: var(--gold-bright);
}

.home-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 1rem;
  margin-top: 4rem;
  padding-top: 1.6rem;
  border-top: 1px solid var(--border);
  color: #95a69c;
  font-size: 0.58rem;
  letter-spacing: 0.12em;
}

.home-foot p {
  margin: 0;
  font-family: var(--font-display);
  color: rgba(18, 163, 124, 0.38);
  letter-spacing: 0.18em;
}

.modal-desc {
  margin: 0 0 1rem;
  color: var(--muted);
  font-size: 0.74rem;
}

@media (max-width: 1050px) {
  .announcement-strip {
    display: flex;
    align-items: flex-start;
    gap: 0.7rem;
    margin: 0.2rem 0 0.8rem;
    padding: 0.7rem 0.85rem;
    border: 1px solid rgba(32, 189, 149, 0.22);
    border-radius: 12px;
    background: #f2fcf7;
  }

  .announcement-mark {
    flex: none;
    padding: 0.2rem 0.5rem;
    border-radius: 5px;
    background: #dff7eb;
    color: #087f63;
    font-size: 0.55rem;
    font-weight: 800;
  }

  .announcement-list {
    display: flex;
    flex-direction: column;
    gap: 0.3rem;
    min-width: 0;
  }

  .announcement-list strong {
    display: block;
    color: #24523f;
    font-size: 0.68rem;
  }

  .announcement-list p {
    margin: 0.08rem 0 0;
    color: #5f7d6c;
    font-size: 0.62rem;
    line-height: 1.5;
    white-space: pre-line;
  }

  .hero {
    grid-template-columns: 1fr;
    min-height: 0;
    gap: 2rem;
    padding-bottom: 2rem;
  }

  .hero-title {
    font-size: clamp(2.8rem, 10vw, 4.5rem);
  }

  .hero-side {
    max-width: 560px;
  }

  .hall-grid {
    grid-template-columns: 1fr;
  }

  .modes-grid {
    grid-template-columns: 1fr;
  }

  .works-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .hero-title {
    font-size: clamp(2.45rem, 13vw, 3.5rem);
  }

  .hero-title .accent {
    padding-left: 0.4rem;
  }

  .hero-lead {
    font-size: 0.8rem;
  }

  .desktop-only {
    display: none;
  }

  .hero-actions .btn {
    flex: 1;
    padding-left: 0.9rem;
    padding-right: 0.9rem;
  }

  .hero-meta {
    gap: 0.7rem;
    flex-wrap: wrap;
  }

  .hero-meta i {
    display: none;
  }

  .hero-meta div {
    flex-direction: column;
    gap: 0.1rem;
  }

  .rooms-panel,
  .leader-side {
    padding: 1.1rem;
  }

  .room-seats {
    display: none;
  }

  .room-row {
    gap: 0.65rem;
  }

  .works-grid {
    grid-template-columns: 1fr;
  }

  .deploy-banner {
    align-items: flex-start;
    flex-wrap: wrap;
  }

  .deploy-banner .btn {
    margin-left: 0.2rem;
  }

  .mode-card {
    padding: 1rem;
  }

  .home-foot {
    flex-direction: column;
    text-align: center;
    gap: 0.5rem;
  }

  .home-foot p {
    order: -1;
  }
}
</style>
