<script setup lang="ts">
import { computed } from 'vue'
import type { GameOverPayload } from '@/types'
import { useAuthStore } from '@/stores/auth'
import PlayerAvatar from '../user/PlayerAvatar.vue'
import Confetti from '../common/Confetti.vue'

const props = defineProps<{ result: GameOverPayload; roomCode: string }>()
const emit = defineEmits<{ close: []; rematch: []; leave: [] }>()
const auth = useAuthStore()

const me = computed(() => props.result.standings.find((s) => s.userId === auth.user?.id))
const won = computed(() => props.result.winners.includes(auth.user?.id || 0))
const podium = computed(() => {
  const sorted = [...props.result.standings]
  return {
    first: sorted.find((s) => s.rank === 1),
    second: sorted.find((s) => s.rank === 2),
    third: sorted.find((s) => s.rank === 3),
    rest: sorted.filter((s) => s.rank > 3),
  }
})
const duration = computed(() => {
  const seconds = Math.max(1, Math.round((props.result.endedAt - props.result.startedAt) / 1000))
  return seconds < 60 ? `${seconds} 秒` : `${Math.round(seconds / 60)} 分钟`
})
</script>

<template>
  <Teleport to="body">
    <div class="result-mask">
      <Confetti :active="won" />
      <div class="result-card panel">
        <div class="result-top">
          <span class="eyebrow">本局结果</span>
          <h2>{{ won ? '你赢啦！' : '本局结束' }}</h2>
          <p>房间 {{ roomCode }} · {{ result.questionCount }} 题 · {{ duration }}</p>
          <span v-if="auth.isGuest" class="guest-result-note"
            >访客对局不保存战绩，登录后才会记录</span
          >
        </div>

        <div class="podium">
          <div v-if="podium.second" class="podium-item second">
            <div class="rank-badge">2</div>
            <PlayerAvatar
              :id="podium.second.userId"
              :nickname="podium.second.nickname"
              :avatar="podium.second.avatar"
              :size="56"
            />
            <strong>{{ podium.second.nickname }}</strong>
            <span>{{ podium.second.score }} 分</span>
          </div>
          <div v-if="podium.first" class="podium-item first">
            <div class="crown">冠</div>
            <PlayerAvatar
              :id="podium.first.userId"
              :nickname="podium.first.nickname"
              :avatar="podium.first.avatar"
              :size="76"
              :ring="false"
            />
            <strong>{{ podium.first.nickname }}</strong>
            <span class="first-score">{{ podium.first.score }} 分</span>
            <small>答对 {{ podium.first.correctCount }} 题</small>
          </div>
          <div v-if="podium.third" class="podium-item third">
            <div class="rank-badge">3</div>
            <PlayerAvatar
              :id="podium.third.userId"
              :nickname="podium.third.nickname"
              :avatar="podium.third.avatar"
              :size="56"
            />
            <strong>{{ podium.third.nickname }}</strong>
            <span>{{ podium.third.score }} 分</span>
          </div>
        </div>

        <div class="my-summary" v-if="me">
          <div>
            <small>我的名次</small>
            <b>第 {{ me.rank }} 名</b>
          </div>
          <div>
            <small>本局得分</small>
            <b class="gold">{{ me.score }}</b>
          </div>
          <div>
            <small>答对题数</small>
            <b>{{ me.correctCount }} / {{ result.questionCount }}</b>
          </div>
        </div>

        <div class="standings">
          <div
            v-for="s in result.standings"
            :key="s.userId"
            class="standing-row"
            :class="{ self: s.userId === auth.user?.id }"
          >
            <span class="rank">{{ String(s.rank).padStart(2, '0') }}</span>
            <PlayerAvatar
              :id="s.userId"
              :nickname="s.nickname"
              :avatar="s.avatar"
              :size="32"
              :ring="false"
            />
            <span class="name">{{ s.nickname }}</span>
            <span class="correct">对 {{ s.correctCount }}</span>
            <strong>{{ s.score }}</strong>
          </div>
        </div>

        <div class="result-actions">
          <button type="button" class="btn btn-ghost" @click="emit('leave')">离开房间</button>
          <button type="button" class="btn btn-ghost" @click="emit('close')">看看战绩</button>
          <button type="button" class="btn" @click="emit('rematch')">再来一局</button>
        </div>
      </div>
    </div>
  </Teleport>
</template>

<style scoped src="../../styles/components/GameResult.css"></style>
