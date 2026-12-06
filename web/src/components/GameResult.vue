<script setup lang="ts">
import { computed } from 'vue'
import type { GameOverPayload } from '@/types'
import { useAuthStore } from '@/stores/auth'
import PlayerAvatar from './PlayerAvatar.vue'
import Confetti from './Confetti.vue'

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

<style scoped>
.result-mask {
  position: fixed;
  inset: 0;
  z-index: 9200;
  display: grid;
  place-items: center;
  padding: 1rem;
  background:
    radial-gradient(circle at 50% 30%, rgba(18, 163, 124, 0.1), transparent 50%),
    rgba(2, 5, 10, 0.82);
  backdrop-filter: blur(12px);
  overflow-y: auto;
}

.result-card {
  width: min(680px, 100%);
  max-height: calc(100vh - 2rem);
  overflow-y: auto;
  padding: 2rem;
  text-align: center;
  background:
    radial-gradient(circle at 50% -10%, rgba(18, 163, 124, 0.12), transparent 42%),
    linear-gradient(160deg, rgba(22, 32, 50, 0.96), rgba(7, 12, 20, 0.98));
  animation: scale-in 0.45s cubic-bezier(0.18, 0.89, 0.32, 1.1);
}

.result-top h2 {
  margin: 0.35rem 0 0.3rem;
  font-family: var(--font-display);
  font-size: clamp(1.8rem, 5vw, 2.6rem);
  letter-spacing: 0.18em;
  background: linear-gradient(180deg, #7fe6c6, #12a37c 62%, #087f63);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

.result-top p {
  margin: 0;
  color: var(--muted);
  font-size: 0.7rem;
  letter-spacing: 0.08em;
}

.podium {
  display: flex;
  align-items: flex-end;
  justify-content: center;
  gap: 0.8rem;
  margin: 2rem 0 1.4rem;
}

.podium-item {
  position: relative;
  flex: 1;
  max-width: 160px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.4rem;
  padding: 1rem 0.55rem 0.8rem;
  border: 1px solid var(--border);
  border-radius: 14px 14px 6px 6px;
  background: rgba(255, 255, 255, 0.022);
}

.podium-item.first {
  padding-top: 1.5rem;
  padding-bottom: 1.3rem;
  border-color: rgba(18, 163, 124, 0.38);
  background: linear-gradient(180deg, rgba(18, 163, 124, 0.13), rgba(18, 163, 124, 0.02));
  box-shadow: 0 0 42px rgba(18, 163, 124, 0.08);
}

.podium-item.second {
  margin-bottom: 0.9rem;
}

.podium-item.third {
  margin-bottom: 0.3rem;
}

.podium-item strong {
  font-family: var(--font-display);
  font-size: 0.84rem;
  font-weight: 500;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.podium-item span {
  color: var(--text-soft);
  font-size: 0.68rem;
}

.podium-item .first-score {
  color: var(--gold-bright);
  font-family: var(--font-display);
  font-size: 1rem;
}

.podium-item small {
  color: var(--muted);
  font-size: 0.6rem;
}

.rank-badge {
  position: absolute;
  top: -10px;
  width: 22px;
  height: 22px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: var(--ink-800);
  border: 1px solid var(--border-strong);
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.65rem;
}

.crown {
  position: absolute;
  top: -13px;
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: #2a1c08;
  background: linear-gradient(145deg, #f4dc9d, #c1984f);
  font-family: var(--font-display);
  font-size: 0.7rem;
  box-shadow: 0 0 20px rgba(18, 163, 124, 0.35);
}

.my-summary {
  display: flex;
  justify-content: center;
  gap: 2rem;
  padding: 0.9rem;
  border-top: 1px solid var(--border);
  border-bottom: 1px solid var(--border);
}

.my-summary div {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
}

.my-summary small {
  color: var(--muted);
  font-size: 0.62rem;
}

.my-summary b {
  font-family: var(--font-display);
  font-size: 1rem;
  font-weight: 500;
}

.standings {
  margin: 0.9rem 0 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
  text-align: left;
}

.standing-row {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  padding: 0.45rem 0.6rem;
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.018);
}

.standing-row.self {
  background: rgba(18, 163, 124, 0.07);
}

.rank {
  width: 24px;
  color: var(--muted);
  font-family: var(--font-display);
  font-size: 0.7rem;
}

.name {
  flex: 1;
  color: var(--text-soft);
  font-size: 0.72rem;
}

.correct {
  color: var(--muted);
  font-size: 0.62rem;
}

.standing-row strong {
  width: 44px;
  text-align: right;
  color: var(--gold-bright);
  font-family: var(--font-display);
  font-size: 0.86rem;
}

.result-actions {
  display: flex;
  justify-content: center;
  gap: 0.6rem;
  flex-wrap: wrap;
  margin-top: 1.4rem;
}

@media (max-width: 540px) {
  .result-card {
    padding: 1.3rem 1rem;
  }

  .podium {
    gap: 0.4rem;
  }

  .podium-item {
    padding: 0.9rem 0.3rem 0.6rem;
  }

  .my-summary {
    gap: 1rem;
  }
}
</style>
