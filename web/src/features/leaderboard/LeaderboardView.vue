<script setup lang="ts">
import PlayerAvatar from '@/components/user/PlayerAvatar.vue'
import { useLeaderboard } from './composables/useLeaderboard'

const { auth, entries, loading, podium, myEntry, totalGames } = useLeaderboard()
</script>

<template>
  <div class="page ranking-page">
    <div class="container">
      <header class="ranking-head">
        <div>
          <span class="eyebrow">排行榜</span>
          <h1>答题高手，<span>都在这了</span></h1>
          <p>用积分和胜率说话，看看谁最会答题。</p>
        </div>
        <div class="head-note">
          <span class="note-seal">榜</span>
          <div>
            <b>积分规则</b>
            <small>综合分 = 积分 × 胜率 · 最少 5 局</small>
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
              <span class="podium-score">{{ podium.second.rankingScore }}</span>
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
              <span class="podium-score">{{ podium.first.rankingScore }}</span>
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
              <span class="podium-score">{{ podium.third.rankingScore }}</span>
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
              <span>综合分</span>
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
              <span class="cell-score">{{ entry.rankingScore }}</span>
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
                    <b>{{ myEntry.rankingScore }}</b
                    ><span>综合分</span>
                  </div>
                  <div>
                    <b>{{ myEntry.totalScore }}</b
                    ><span>积分</span>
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
                <li><span>答对</span><b>基础 110 ~ 130 分</b></li>
                <li><span>速度加成</span><b>最高 45 分</b></li>
                <li><span>连对加成</span><b>每连 +10，最多 +40</b></li>
                <li><span>答错</span><b>按难度扣分，快速答错翻倍</b></li>
                <li><span>排行榜</span><b>积分 × 胜率，满 5 局</b></li>
              </ul>
              <p>排行榜综合分 = 积分 × 胜率，满 5 局有效对局才会上榜。</p>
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

<style scoped src="../../styles/views/LeaderboardView.css"></style>
