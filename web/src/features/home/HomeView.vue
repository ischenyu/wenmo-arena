<script setup lang="ts">
import SealLogo from '@/components/user/SealLogo.vue'
import BaseModal from '@/components/common/BaseModal.vue'
import RoomSettingsForm from '@/components/game/RoomSettingsForm.vue'
import WorkCard from '@/components/game/WorkCard.vue'
import PlayerAvatar from '@/components/user/PlayerAvatar.vue'
import { useHome } from './composables/useHome'

const {
  auth,
  room,
  socket,
  app,
  announcements,
  meta,
  works,
  leaderboard,
  qtypes,
  subjects,
  loading,
  createOpen,
  creating,
  quickLoading,
  joinCode,
  pending,
  sampleQuestion,
  config,
  waitingRooms,
  playingRooms,
  readyRooms,
  myRank,
  quickMatch,
  joinRoom,
  joinRoomCard,
  openCreate,
  createRoom,
  openWork,
  refreshRooms,
} = useHome()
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
                :avatar="entry.avatar"
                :size="34"
                :ring="false"
              />
              <span class="leader-name">{{ entry.nickname }}</span>
              <b>{{ entry.rankingScore }}</b>
            </RouterLink>
          </div>
          <div v-else class="empty small-empty">
            <span class="empty-mark">榜</span>
            <p>还没有人上榜，快来完成第一局。</p>
          </div>

          <div class="leader-foot">
            <span>综合分 = 积分 × 胜率</span>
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
        <a
          href="https://github.com/xiaoyang111222/cn-math-taxonomy"
          target="_blank"
          rel="noopener noreferrer"
          >题库数据来源 · CC BY-NC 4.0</a
        >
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

<style scoped src="../../styles/views/HomeView.css"></style>
