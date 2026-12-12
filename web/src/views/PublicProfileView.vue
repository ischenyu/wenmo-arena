<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { api } from '@/lib/api'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import type { MatchHistory, PublicProfile } from '@/types'
import PlayerAvatar from '@/components/PlayerAvatar.vue'

const route = useRoute()
const auth = useAuthStore()
const ui = useUIStore()

const profile = ref<PublicProfile | null>(null)
const loading = ref(true)
const error = ref('')

const user = computed(() => profile.value?.user)
const history = computed(() => profile.value?.history || [])
const isSelf = computed(() => Boolean(user.value && auth.user?.id === user.value.id))
const winRate = computed(() => {
  const played = user.value?.gamesPlayed || 0
  return played ? Math.round(((user.value?.wins || 0) / played) * 100) : 0
})
const totalCorrect = computed(() => history.value.reduce((sum, item) => sum + item.correctCount, 0))
const bestScore = computed(() => history.value.reduce((max, item) => Math.max(max, item.score), 0))
const bestRank = computed(() => {
  if (!history.value.length) return 0
  return Math.min(...history.value.map((item) => item.rank))
})
const achievements = computed(() => [
  {
    key: 'first',
    mark: '初',
    label: '第一次答题',
    desc: '完成首场对局',
    unlocked: (user.value?.gamesPlayed || 0) >= 1,
  },
  {
    key: 'ten',
    mark: '十',
    label: '十局达人',
    desc: '累计完成 10 局',
    unlocked: (user.value?.gamesPlayed || 0) >= 10,
  },
  {
    key: 'win',
    mark: '魁',
    label: '拿个第一',
    desc: '获得一次第一名',
    unlocked: (user.value?.wins || 0) >= 1,
  },
  {
    key: 'rate',
    mark: '胜',
    label: '常胜将军',
    desc: '胜率达到 60%',
    unlocked: winRate.value >= 60 && (user.value?.gamesPlayed || 0) >= 5,
  },
])

function formatDate(value: string) {
  const date = new Date(value)
  return (
    date.toLocaleDateString('zh-CN', { month: '2-digit', day: '2-digit' }) +
    ' ' +
    date.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
  )
}

function modeLabel(item: MatchHistory) {
  return item.roomCode.startsWith('F2F-') ? '面对面' : '房间对局'
}

async function load() {
  loading.value = true
  error.value = ''
  const id = Number(route.params.id)
  if (!Number.isInteger(id) || id <= 0) {
    error.value = '用户不存在或已停用'
    loading.value = false
    return
  }
  try {
    profile.value = await api.publicUser(id)
  } catch (err) {
    error.value = err instanceof Error ? err.message : '玩家主页加载失败'
    ui.error(error.value)
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page public-page">
    <div class="container">
      <div class="public-back">
        <RouterLink to="/leaderboard">← 返回排行榜</RouterLink>
        <RouterLink v-if="isSelf" to="/profile">编辑我的资料 →</RouterLink>
      </div>

      <div v-if="loading" class="public-loading panel">
        <span class="spinner" /> 正在读取玩家主页…
      </div>

      <div v-else-if="error || !profile || !user" class="empty panel public-empty">
        <span class="empty-mark">客</span>
        <div>
          <strong>{{ error || '玩家不存在' }}</strong>
          <p>只能查看已注册且正常状态的玩家主页。</p>
        </div>
        <RouterLink to="/leaderboard" class="btn btn-sm">去排行榜</RouterLink>
      </div>

      <template v-else>
        <header class="public-hero panel">
          <span class="hero-mark">文</span>
          <PlayerAvatar
            :id="user.id"
            :nickname="user.nickname"
            :avatar="user.avatar"
            :size="104"
            :ring="false"
          />
          <div class="hero-info">
            <span class="eyebrow">玩家主页</span>
            <div class="hero-name">
              <h1>{{ user.nickname }}</h1>
              <span class="chip">玩家</span>
            </div>
            <span class="hero-username">@{{ user.username }}</span>
            <span v-if="user.ipLocation" class="hero-ip">IP属地：{{ user.ipLocation }}</span>
            <p>
              加入于 {{ new Date(user.createdAt).toLocaleDateString('zh-CN') }} ·
              一起答题，一起进步。
            </p>
          </div>
          <div class="hero-stats">
            <div>
              <b>{{ user.totalScore }}</b>
              <span>总积分</span>
            </div>
            <div>
              <b>{{ user.gamesPlayed }}</b>
              <span>对局</span>
            </div>
            <div>
              <b>{{ user.wins }}</b>
              <span>胜局</span>
            </div>
            <div>
              <b>{{ winRate }}<small>%</small></b>
              <span>胜率</span>
            </div>
          </div>
        </header>

        <div class="public-grid">
          <section class="history-panel panel">
            <div class="section-head">
              <div>
                <span class="eyebrow">公开战绩</span>
                <h2>最近对局</h2>
                <p>最近 {{ history.length || 10 }} 场公开记录。</p>
              </div>
              <div class="quick-stats">
                <span
                  >最高单局 <b>{{ bestScore }}</b></span
                >
                <span
                  >最佳名次 <b>{{ bestRank ? `#${bestRank}` : '—' }}</b></span
                >
              </div>
            </div>

            <div v-if="history.length" class="history-list">
              <div v-for="item in history" :key="item.id" class="history-row">
                <div class="history-date">
                  <span>{{ formatDate(item.endedAt).split(' ')[0] }}</span>
                  <small>{{ formatDate(item.endedAt).split(' ')[1] }}</small>
                </div>
                <div class="history-room">
                  <span class="room-tag">{{ item.roomCode }}</span>
                  <small
                    >{{ modeLabel(item) }} · {{ item.players }} 人 ·
                    {{ item.questionCount }} 题</small
                  >
                </div>
                <div class="history-correct">
                  <span>答对 {{ item.correctCount }}</span>
                  <small>/ {{ item.questionCount }}</small>
                </div>
                <div class="history-rank" :class="`rank-${Math.min(item.rank, 4)}`">
                  <b>#{{ item.rank }}</b>
                  <small>{{ item.rank === 1 ? '第一' : item.rank <= 3 ? '上榜' : '完赛' }}</small>
                </div>
                <div class="history-score">{{ item.score }}<small> 分</small></div>
              </div>
            </div>
            <div v-else class="empty">
              <span class="empty-mark">局</span>
              <div>
                <strong>尚无公开对局记录</strong>
                <p>完成一局后，这里会留下足迹。</p>
              </div>
            </div>
          </section>

          <aside class="public-side">
            <div class="achievements panel-flat">
              <div class="side-title">
                <span>成就徽章</span>
                <small
                  >{{ achievements.filter((item) => item.unlocked).length }} /
                  {{ achievements.length }}</small
                >
              </div>
              <div class="badge-grid">
                <div
                  v-for="badge in achievements"
                  :key="badge.key"
                  class="badge"
                  :class="{ locked: !badge.unlocked }"
                >
                  <span class="badge-mark">{{ badge.mark }}</span>
                  <div>
                    <strong>{{ badge.label }}</strong>
                    <small>{{ badge.desc }}</small>
                  </div>
                </div>
              </div>
            </div>

            <div class="summary-card panel-flat">
              <div class="side-title"><span>数据摘要</span></div>
              <div class="summary-line">
                <span>累计答对</span><b>{{ totalCorrect }} 题</b>
              </div>
              <div class="summary-line">
                <span>总积分</span><b>{{ user.totalScore }}</b>
              </div>
              <div class="summary-line">
                <span>对局次数</span><b>{{ user.gamesPlayed }}</b>
              </div>
              <div class="summary-line">
                <span>胜率</span><b>{{ winRate }}%</b>
              </div>
            </div>

            <blockquote class="public-quote">每天进步一点点，答题越来越顺手。</blockquote>
          </aside>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.public-page {
  padding: 1.1rem 0 3rem;
}

.public-back {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.35rem 0 0.9rem;
  color: var(--muted);
  font-size: 0.64rem;
}

.public-back a {
  color: var(--muted);
}

.public-back a:hover {
  color: var(--gold);
}

.public-loading {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.6rem;
  padding: 4rem 1rem;
  color: var(--muted);
  font-size: 0.72rem;
}

.public-empty {
  min-height: 260px;
}

.public-hero {
  position: relative;
  display: flex;
  align-items: center;
  gap: 1.4rem;
  padding: 1.7rem;
  overflow: hidden;
  background:
    radial-gradient(circle at 82% -10%, rgba(18, 163, 124, 0.15), transparent 44%),
    linear-gradient(145deg, rgba(30, 47, 60, 0.84), rgba(12, 19, 29, 0.94));
}

.hero-mark {
  position: absolute;
  right: 2rem;
  bottom: -2.4rem;
  color: rgba(18, 163, 124, 0.05);
  font-family: var(--font-display);
  font-size: 11rem;
  line-height: 1;
  pointer-events: none;
}

.hero-info {
  position: relative;
  flex: 1;
  min-width: 0;
}

.hero-name {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  flex-wrap: wrap;
}

.hero-name h1 {
  margin: 0.25rem 0 0;
  color: var(--paper);
  font-family: var(--font-display);
  font-size: clamp(1.5rem, 3vw, 2rem);
  font-weight: 600;
  letter-spacing: 0.06em;
}

.hero-username {
  display: block;
  margin-top: 0.15rem;
  color: var(--muted);
  font-size: 0.62rem;
}

.hero-ip {
  display: inline-block;
  margin-top: 0.35rem;
  padding: 0.12rem 0.42rem;
  border: 1px solid var(--border);
  border-radius: 4px;
  color: var(--muted);
  font-size: 0.56rem;
}

.hero-info p {
  margin: 0.55rem 0 0;
  color: var(--muted);
  font-size: 0.66rem;
}

.hero-stats {
  position: relative;
  display: flex;
  gap: clamp(1rem, 2.5vw, 2.2rem);
  padding-left: 1.5rem;
  border-left: 1px solid var(--border);
}

.hero-stats div {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
}

.hero-stats b {
  color: var(--gold-bright);
  font-family: var(--font-display);
  font-size: 1.5rem;
  font-weight: 500;
}

.hero-stats b small {
  color: var(--gold-dim);
  font-size: 0.7rem;
}

.hero-stats span {
  color: var(--muted);
  font-size: 0.56rem;
}

.public-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(260px, 0.65fr);
  gap: 1rem;
  margin-top: 1rem;
}

.history-panel {
  padding: 1.4rem;
}

.section-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 1rem;
}

.section-head h2 {
  margin: 0.2rem 0;
  color: var(--paper);
  font-family: var(--font-display);
  font-size: 1.15rem;
  font-weight: 500;
}

.section-head p {
  margin: 0;
  color: var(--muted);
  font-size: 0.6rem;
}

.quick-stats {
  display: flex;
  gap: 1rem;
  color: var(--muted);
  font-size: 0.6rem;
}

.quick-stats b {
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.8rem;
  font-weight: 500;
}

.history-list {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
}

.history-row {
  display: flex;
  align-items: center;
  gap: 1rem;
  padding: 0.7rem 0.55rem;
  border-radius: 8px;
  transition: background 0.2s;
}

.history-row:hover {
  background: rgba(255, 255, 255, 0.022);
}

.history-date {
  width: 62px;
  display: flex;
  flex-direction: column;
  color: var(--text-soft);
  font-size: 0.62rem;
}

.history-date small,
.history-room small {
  color: var(--muted);
  font-size: 0.54rem;
}

.history-room {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 0.15rem;
  min-width: 0;
}

.room-tag {
  width: fit-content;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  padding: 0.13rem 0.35rem;
  border: 1px solid var(--border);
  border-radius: 4px;
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.6rem;
  letter-spacing: 0.08em;
}

.history-correct {
  width: 90px;
  color: var(--text-soft);
  font-size: 0.64rem;
}

.history-correct small {
  color: var(--muted);
  font-size: 0.55rem;
}

.history-rank {
  width: 52px;
  display: flex;
  flex-direction: column;
  align-items: center;
}

.history-rank b {
  color: var(--muted);
  font-family: var(--font-display);
  font-size: 0.8rem;
  font-weight: 500;
}

.history-rank.rank-1 b {
  color: var(--gold-bright);
}

.history-rank.rank-2 b,
.history-rank.rank-3 b {
  color: var(--gold);
}

.history-rank small {
  color: var(--muted);
  font-size: 0.5rem;
}

.history-score {
  width: 72px;
  text-align: right;
  color: var(--gold-bright);
  font-family: var(--font-display);
  font-size: 1rem;
}

.history-score small {
  color: var(--muted);
  font-size: 0.55rem;
}

.public-side {
  display: flex;
  flex-direction: column;
  gap: 0.8rem;
}

.achievements,
.summary-card {
  padding: 1rem;
}

.side-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 0.7rem;
  color: var(--text-soft);
  font-family: var(--font-display);
  font-size: 0.8rem;
  letter-spacing: 0.08em;
}

.side-title small {
  color: var(--muted);
  font-family: var(--font-body);
  font-size: 0.55rem;
}

.badge-grid {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.badge {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.45rem;
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.02);
}

.badge.locked {
  opacity: 0.38;
  filter: grayscale(0.6);
}

.badge-mark {
  flex: none;
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border-radius: 7px;
  border: 1px solid rgba(18, 163, 124, 0.22);
  background: rgba(18, 163, 124, 0.07);
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.72rem;
}

.badge strong {
  display: block;
  color: var(--text-soft);
  font-size: 0.65rem;
  font-weight: 500;
}

.badge small {
  color: var(--muted);
  font-size: 0.52rem;
}

.summary-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.55rem 0.15rem;
  border-bottom: 1px solid rgba(18, 163, 124, 0.07);
  color: var(--muted);
  font-size: 0.65rem;
}

.summary-line:last-child {
  border-bottom: none;
}

.summary-line b {
  color: var(--gold-bright);
  font-family: var(--font-display);
  font-size: 0.85rem;
  font-weight: 500;
}

.public-quote {
  margin: 0;
  padding: 0.8rem 1rem;
  border-left: 2px solid rgba(18, 163, 124, 0.28);
  color: var(--muted);
  font-family: var(--font-display);
  font-size: 0.68rem;
  line-height: 1.8;
}

@media (max-width: 900px) {
  .public-hero {
    flex-wrap: wrap;
    align-items: flex-start;
  }

  .hero-stats {
    width: 100%;
    padding: 0.7rem 0 0;
    border-top: 1px solid var(--border);
    border-left: none;
  }

  .public-grid {
    grid-template-columns: 1fr;
  }

  .public-side {
    display: grid;
    grid-template-columns: 1fr 1fr;
  }

  .public-quote {
    grid-column: 1 / -1;
  }
}

@media (max-width: 600px) {
  .public-side {
    grid-template-columns: 1fr;
  }

  .public-quote {
    grid-column: auto;
  }

  .quick-stats,
  .history-date,
  .history-correct {
    display: none;
  }

  .history-rank {
    width: 38px;
  }

  .history-score {
    width: 56px;
    font-size: 0.85rem;
  }
}
</style>
