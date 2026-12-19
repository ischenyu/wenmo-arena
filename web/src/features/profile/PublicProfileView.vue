<script setup lang="ts">
import PlayerAvatar from '@/components/user/PlayerAvatar.vue'
import MatchHistoryList from './components/MatchHistoryList.vue'
import AchievementsPanel from './components/AchievementsPanel.vue'
import { usePublicProfile } from './composables/usePublicProfile'
import { assetURL } from '@/config/server'

const {
  profile,
  loading,
  error,
  user,
  history,
  isSelf,
  winRate,
  totalCorrect,
  bestScore,
  bestRank,
  achievements,
} = usePublicProfile()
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
        <header
          class="public-hero panel"
          :class="{ 'has-background': user.background }"
          :style="
            user.background
              ? {
                  backgroundImage: `linear-gradient(90deg, rgba(255,255,255,.94), rgba(255,255,255,.66)), url(${assetURL(user.background)})`,
                  backgroundSize: 'cover',
                  backgroundPosition: 'center',
                }
              : undefined
          "
        >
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

            <MatchHistoryList
              :items="history"
              show-mode
              empty-title="尚无公开对局记录"
              empty-text="完成一局后，这里会留下足迹。"
            />
          </section>

          <aside class="public-side">
            <AchievementsPanel :items="achievements" />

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

<style scoped src="../../styles/views/PublicProfileView.css"></style>
