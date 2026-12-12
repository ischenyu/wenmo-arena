<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { api } from '@/lib/api'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import type { LeaderboardEntry } from '@/types'
import PlayerAvatar from '@/components/PlayerAvatar.vue'

const auth = useAuthStore()
const ui = useUIStore()
const entries = ref<LeaderboardEntry[]>([])
const loading = ref(true)

const podium = computed(() => ({
  first: entries.value.find((e) => e.rank === 1),
  second: entries.value.find((e) => e.rank === 2),
  third: entries.value.find((e) => e.rank === 3),
  rest: entries.value.filter((e) => e.rank > 3),
}))

const myEntry = computed(() => entries.value.find((e) => e.userId === auth.user?.id))
const totalGames = computed(() => entries.value.reduce((sum, e) => sum + e.gamesPlayed, 0))

onMounted(async () => {
  try {
    const data = await api.leaderboard(50)
    entries.value = data.items
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '排行榜加载失败')
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="page ranking-page">
    <div class="container">
      <header class="ranking-head">
        <div>
          <span class="eyebrow">排行榜</span>
          <h1>答题高手，<span>都在这了</span></h1>
          <p>用积分说话，看看谁最会答题。</p>
        </div>
        <div class="head-note">
          <span class="note-seal">榜</span>
          <div>
            <b>积分规则</b>
            <small>答对得分 · 速度加成 · 连对加成</small>
          </div>
        </div>
      </header>

      <div v-if="loading" class="loading-state"><span class="spinner" /> 正在誊录榜单…</div>

      <template v-else-if="entries.length">
        <section class="podium-stage">
          <div class="podium-glow" />
          <div class="podium-wrap">
            <div v-if="podium.second" class="podium-card second">
              <span class="podium-rank">02</span>
              <PlayerAvatar
                :id="podium.second.userId"
                :nickname="podium.second.nickname"
                :avatar="podium.second.avatar"
                :size="66"
              />
              <RouterLink :to="`/users/${podium.second.userId}`" class="podium-name">{{
                podium.second.nickname
              }}</RouterLink>
              <span v-if="podium.second.ipLocation" class="podium-ip"
                >IP属地：{{ podium.second.ipLocation }}</span
              >
              <span class="podium-score">{{ podium.second.totalScore }}</span>
              <small>{{ podium.second.winRate }}% 胜率 · {{ podium.second.gamesPlayed }} 局</small>
              <div class="podium-base">亚</div>
            </div>
            <div v-if="podium.first" class="podium-card first">
              <div class="laurel">魁</div>
              <PlayerAvatar
                :id="podium.first.userId"
                :nickname="podium.first.nickname"
                :avatar="podium.first.avatar"
                :size="88"
                :ring="false"
              />
              <RouterLink :to="`/users/${podium.first.userId}`" class="podium-name">{{
                podium.first.nickname
              }}</RouterLink>
              <span v-if="podium.first.ipLocation" class="podium-ip"
                >IP属地：{{ podium.first.ipLocation }}</span
              >
              <span class="podium-score">{{ podium.first.totalScore }}</span>
              <small>{{ podium.first.winRate }}% 胜率 · {{ podium.first.gamesPlayed }} 局</small>
              <div class="podium-base">元</div>
            </div>
            <div v-if="podium.third" class="podium-card third">
              <span class="podium-rank">03</span>
              <PlayerAvatar
                :id="podium.third.userId"
                :nickname="podium.third.nickname"
                :avatar="podium.third.avatar"
                :size="66"
              />
              <RouterLink :to="`/users/${podium.third.userId}`" class="podium-name">{{
                podium.third.nickname
              }}</RouterLink>
              <span v-if="podium.third.ipLocation" class="podium-ip"
                >IP属地：{{ podium.third.ipLocation }}</span
              >
              <span class="podium-score">{{ podium.third.totalScore }}</span>
              <small>{{ podium.third.winRate }}% 胜率 · {{ podium.third.gamesPlayed }} 局</small>
              <div class="podium-base">探</div>
            </div>
          </div>
        </section>

        <div class="ranking-body">
          <section class="rank-table panel">
            <div class="table-head">
              <span>名次</span>
              <span>玩家</span>
              <span>对局</span>
              <span>胜率</span>
              <span>积分</span>
            </div>
            <div
              v-for="entry in podium.rest"
              :key="entry.userId"
              class="table-row"
              :class="{ self: entry.userId === auth.user?.id }"
            >
              <span class="cell-rank">{{ String(entry.rank).padStart(2, '0') }}</span>
              <RouterLink :to="`/users/${entry.userId}`" class="cell-user">
                <PlayerAvatar
                  :id="entry.userId"
                  :nickname="entry.nickname"
                  :avatar="entry.avatar"
                  :size="34"
                  :ring="false"
                />
                <span>
                  <b>{{ entry.nickname }}</b>
                  <small
                    >@{{ entry.username
                    }}<template v-if="entry.ipLocation"> · {{ entry.ipLocation }}</template></small
                  >
                </span>
              </RouterLink>
              <span class="cell-games">{{ entry.gamesPlayed }}</span>
              <span class="cell-rate">{{ entry.winRate }}%</span>
              <span class="cell-score">{{ entry.totalScore }}</span>
            </div>
            <div v-if="!podium.rest.length" class="table-empty">榜单刚刚开启，等更多玩家上榜。</div>
          </section>

          <aside class="rank-side">
            <div class="my-rank panel" :class="{ unranked: !myEntry }">
              <span class="eyebrow">我的排名</span>
              <template v-if="myEntry">
                <div class="my-rank-main">
                  <span class="my-number">#{{ myEntry.rank }}</span>
                  <PlayerAvatar
                    :id="myEntry.userId"
                    :nickname="myEntry.nickname"
                    :avatar="myEntry.avatar"
                    :size="50"
                    :ring="false"
                  />
                </div>
                <strong>{{ myEntry.nickname }}</strong>
                <div class="my-stats">
                  <div>
                    <b>{{ myEntry.totalScore }}</b
                    ><span>积分</span>
                  </div>
                  <div>
                    <b>{{ myEntry.gamesPlayed }}</b
                    ><span>对局</span>
                  </div>
                  <div>
                    <b>{{ myEntry.winRate }}%</b><span>胜率</span>
                  </div>
                </div>
              </template>
              <template v-else>
                <div class="unranked-mark">还没上榜</div>
                <p>完成第一场对局，即可在排行榜留下名字。</p>
                <RouterLink to="/" class="btn btn-sm">去答题</RouterLink>
              </template>
            </div>

            <div class="rank-notes panel-flat">
              <h3>怎么计分</h3>
              <ul>
                <li><span>答对</span><b>100 分</b></li>
                <li><span>速度加成</span><b>最高 45 分</b></li>
                <li><span>连对加成</span><b>每连 +10，最多 +40</b></li>
                <li><span>难度加成</span><b>每题 +10 ~ +30</b></li>
              </ul>
              <p>只以本局表现计分，不设扣分。</p>
            </div>
          </aside>
        </div>

        <footer class="rank-foot">
          <span>共 {{ entries.length }} 位玩家上榜 · 累计 {{ totalGames }} 场对局</span>
          <span>今天也要开心答题呀。</span>
        </footer>
      </template>

      <div v-else class="empty panel empty-rank">
        <span class="empty-mark">榜</span>
        <div>
          <strong>排行榜尚空</strong>
          <p>完成第一场对局，来拿下榜单第一。</p>
        </div>
        <RouterLink to="/" class="btn btn-sm">去玩一局</RouterLink>
      </div>
    </div>
  </div>
</template>

<style scoped>
.ranking-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 2rem;
  padding: 1.5rem 0 1rem;
}

.ranking-head h1 {
  margin: 0.5rem 0 0.6rem;
  font-family: var(--font-display);
  font-size: clamp(2rem, 4.3vw, 3.4rem);
  font-weight: 600;
  letter-spacing: 0.05em;
}

.ranking-head h1 span {
  color: var(--gold);
}

.ranking-head p {
  margin: 0;
  color: var(--text-soft);
  font-size: 0.8rem;
}

.head-note {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  padding: 0.55rem 0.8rem;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.02);
}

.note-seal {
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border-radius: 6px;
  background: rgba(18, 163, 124, 0.1);
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.8rem;
}

.head-note b {
  display: block;
  font-size: 0.68rem;
  font-weight: 500;
}

.head-note small {
  color: var(--muted);
  font-size: 0.55rem;
}

.loading-state {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.6rem;
  min-height: 40vh;
  color: var(--muted);
  font-size: 0.72rem;
}

.podium-stage {
  position: relative;
  margin: 2rem 0 2.5rem;
  padding: 1.2rem 0 0;
}

.podium-glow {
  position: absolute;
  inset: 10% 20% 0;
  background: radial-gradient(ellipse at 50% 20%, rgba(18, 163, 124, 0.13), transparent 65%);
  filter: blur(20px);
  pointer-events: none;
}

.podium-wrap {
  position: relative;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  gap: 1.2rem;
  max-width: 760px;
  margin: 0 auto;
}

.podium-card {
  position: relative;
  flex: 1;
  max-width: 220px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.35rem;
  padding: 1.4rem 1rem 0;
  border: 1px solid var(--border);
  border-radius: 16px 16px 3px 3px;
  background: linear-gradient(180deg, rgba(26, 38, 59, 0.5), rgba(8, 13, 22, 0.6));
  animation: rise-in 0.6s both;
}

.podium-card.first {
  padding-top: 2rem;
  padding-bottom: 0.3rem;
  order: 2;
  border-color: rgba(18, 163, 124, 0.42);
  background:
    radial-gradient(circle at 50% 0%, rgba(18, 163, 124, 0.16), transparent 55%),
    linear-gradient(180deg, rgba(31, 43, 64, 0.6), rgba(8, 13, 22, 0.65));
  box-shadow: 0 0 60px rgba(18, 163, 124, 0.08);
}

.podium-card.second {
  order: 1;
  margin-bottom: 1.3rem;
  animation-delay: 0.08s;
}

.podium-card.third {
  order: 3;
  margin-bottom: 0.6rem;
  animation-delay: 0.16s;
}

.laurel {
  position: absolute;
  top: -15px;
  width: 32px;
  height: 32px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: linear-gradient(145deg, #f4dc9d, #bb9148);
  color: #2a1b06;
  font-family: var(--font-display);
  font-size: 0.78rem;
  box-shadow: 0 0 26px rgba(18, 163, 124, 0.4);
}

.podium-rank {
  color: var(--gold-dim);
  font-family: var(--font-display);
  font-size: 0.62rem;
  letter-spacing: 0.2em;
}

.podium-card strong,
.podium-name {
  margin-top: 0.25rem;
  color: var(--text);
  font-family: var(--font-display);
  font-size: 0.9rem;
  font-weight: 500;
}

.podium-name:hover {
  color: var(--gold-bright);
}

.podium-score {
  font-family: var(--font-display);
  font-size: 1.5rem;
  color: var(--gold-bright);
}

.podium-card.first .podium-score {
  font-size: 1.9rem;
}

.podium-card small {
  color: var(--muted);
  font-size: 0.55rem;
}

.podium-ip {
  color: var(--muted);
  font-size: 0.53rem;
  letter-spacing: 0.02em;
}

.podium-base {
  width: 100%;
  margin-top: 0.8rem;
  padding: 0.55rem;
  border-top: 1px solid var(--border);
  text-align: center;
  color: rgba(18, 163, 124, 0.24);
  font-family: var(--font-display);
  font-size: 1.2rem;
}

.ranking-body {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 300px;
  gap: 1.2rem;
  align-items: start;
}

.rank-table {
  overflow: hidden;
}

.table-head,
.table-row {
  display: grid;
  grid-template-columns: 64px minmax(0, 1fr) 72px 72px 88px;
  align-items: center;
  gap: 0.5rem;
  padding: 0.8rem 1.1rem;
}

.table-head {
  color: var(--muted);
  font-size: 0.58rem;
  letter-spacing: 0.1em;
  border-bottom: 1px solid var(--border);
  background: rgba(255, 255, 255, 0.015);
}

.table-row {
  border-bottom: 1px solid rgba(18, 163, 124, 0.06);
  transition: background 0.2s;
}

.table-row:last-child {
  border-bottom: none;
}

.table-row:hover {
  background: rgba(255, 255, 255, 0.018);
}

.table-row.self {
  background: rgba(18, 163, 124, 0.05);
}

.cell-rank {
  color: var(--gold-dim);
  font-family: var(--font-display);
  font-size: 0.8rem;
}

.cell-user {
  display: flex;
  color: inherit;
  align-items: center;
  gap: 0.6rem;
  min-width: 0;
}

.cell-user > span {
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.cell-user b {
  font-size: 0.74rem;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cell-user small {
  color: var(--muted);
  font-size: 0.55rem;
}

.cell-games,
.cell-rate {
  color: var(--muted);
  font-size: 0.68rem;
}

.cell-score {
  color: var(--gold-bright);
  font-family: var(--font-display);
  font-size: 0.92rem;
}

.table-empty {
  padding: 2rem;
  text-align: center;
  color: var(--muted);
  font-size: 0.68rem;
}

.rank-side {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.my-rank {
  padding: 1.2rem;
  text-align: center;
  background:
    radial-gradient(circle at 50% 0%, rgba(18, 163, 124, 0.08), transparent 60%),
    linear-gradient(160deg, rgba(23, 34, 53, 0.6), rgba(8, 13, 22, 0.7));
}

.my-rank-main {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.7rem;
  margin: 0.8rem 0 0.4rem;
}

.my-number {
  font-family: var(--font-display);
  font-size: 2rem;
  color: var(--gold-bright);
}

.my-rank > strong {
  font-family: var(--font-display);
  font-size: 0.9rem;
  font-weight: 500;
}

.my-stats {
  display: flex;
  justify-content: space-around;
  margin-top: 1rem;
  padding-top: 0.8rem;
  border-top: 1px solid var(--border);
}

.my-stats div {
  display: flex;
  flex-direction: column;
  gap: 0.15rem;
}

.my-stats b {
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.95rem;
  font-weight: 500;
}

.my-stats span {
  color: var(--muted);
  font-size: 0.55rem;
}

.unranked-mark {
  padding: 1rem;
  font-family: var(--font-display);
  font-size: 2rem;
  color: rgba(18, 163, 124, 0.2);
}

.my-rank p {
  color: var(--muted);
  font-size: 0.68rem;
  line-height: 1.7;
}

.rank-notes {
  padding: 1rem;
}

.rank-notes h3 {
  margin: 0 0 0.7rem;
  font-family: var(--font-display);
  font-size: 0.85rem;
  font-weight: 500;
}

.rank-notes ul {
  list-style: none;
  padding: 0;
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.rank-notes li {
  display: flex;
  justify-content: space-between;
  color: var(--muted);
  font-size: 0.62rem;
}

.rank-notes li b {
  color: var(--text-soft);
  font-weight: 500;
}

.rank-notes p {
  margin: 0.7rem 0 0;
  padding-top: 0.6rem;
  border-top: 1px solid var(--border);
  color: var(--muted);
  font-size: 0.56rem;
}

.rank-foot {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
  margin-top: 2rem;
  color: var(--muted);
  font-size: 0.58rem;
}

.rank-foot span:last-child {
  font-family: var(--font-display);
  color: rgba(18, 163, 124, 0.38);
}

.empty-rank {
  flex-direction: row;
  justify-content: center;
  text-align: left;
  padding: 2.5rem;
}

.empty-rank strong {
  font-family: var(--font-display);
  font-size: 1.1rem;
  color: var(--text-soft);
}

.empty-rank p {
  margin: 0.3rem 0 0;
  font-size: 0.7rem;
}

@media (max-width: 900px) {
  .ranking-body {
    grid-template-columns: 1fr;
  }

  .rank-side {
    display: grid;
    grid-template-columns: 1fr 1fr;
  }
}

@media (max-width: 720px) {
  .ranking-head {
    align-items: flex-start;
    flex-direction: column;
    gap: 1rem;
  }

  .head-note {
    align-self: stretch;
  }

  .podium-wrap {
    gap: 0.4rem;
  }

  .podium-card {
    padding: 1rem 0.4rem 0;
  }

  .podium-card.first {
    padding-top: 1.5rem;
  }

  .podium-card strong {
    font-size: 0.72rem;
  }

  .podium-score {
    font-size: 1.15rem;
  }

  .podium-card small {
    display: none;
  }

  .table-head,
  .table-row {
    grid-template-columns: 40px minmax(0, 1fr) 52px 72px;
    padding: 0.7rem;
  }

  .cell-games {
    display: none;
  }
}

@media (max-width: 560px) {
  .rank-side {
    grid-template-columns: 1fr;
  }

  .rank-foot {
    flex-direction: column;
  }

  .table-head,
  .table-row {
    grid-template-columns: 34px minmax(0, 1fr) 64px;
  }

  .cell-rate {
    display: none;
  }
}
</style>
