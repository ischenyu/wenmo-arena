<script setup lang="ts">
import { computed } from 'vue'
import { useVoiceStore } from '@/stores/voice'
import { useRoomStore } from '@/stores/room'
import { useAuthStore } from '@/stores/auth'
import PlayerAvatar from './PlayerAvatar.vue'

const voice = useVoiceStore()
const room = useRoomStore()
const auth = useAuthStore()

const voicePlayers = computed(() =>
  voice.participants.map((p) => {
    const player = room.room?.players.find((item) => item.userId === p.userId)
    return {
      ...p,
      avatar: player?.avatar || '',
      isSelf: p.userId === auth.user?.id,
      level: p.userId === auth.user?.id ? voice.micLevel : voice.levels[p.userId] || 0,
    }
  }),
)

const connectedLabel = computed(() => {
  if (!voice.enabled) return '未开启'
  if (voice.listeningOnly) return '只听'
  if (voice.mode === 'relay') return '中转'
  return voice.connectedPeers === Math.max(1, voice.others.length) ? 'P2P' : '连接中'
})
</script>

<template>
  <section class="voice-panel">
    <div class="voice-head">
      <div class="voice-title">
        <span
          class="mic-glyph"
          :class="{ on: voice.enabled, active: voice.micLevel > 0.08 && !voice.localMuted }"
        >
          <svg viewBox="0 0 24 24" width="16" height="16" aria-hidden="true">
            <rect
              x="9"
              y="3"
              width="6"
              height="11"
              rx="3"
              fill="none"
              stroke="currentColor"
              stroke-width="1.6"
            />
            <path
              d="M6 11a6 6 0 0 0 12 0M12 17v4M9 21h6"
              fill="none"
              stroke="currentColor"
              stroke-width="1.6"
              stroke-linecap="round"
            />
          </svg>
        </span>
        <div>
          <strong>语音聊天</strong>
          <span class="voice-sub">优先直连 · 自动中继</span>
        </div>
      </div>
      <span
        v-if="voice.enabled"
        class="chip"
        :class="voice.mode === 'relay' ? 'chip-gold' : 'chip-jade'"
      >
        {{ connectedLabel }}
      </span>
    </div>

    <div v-if="!voice.enabled" class="voice-off">
      <p>
        {{ voice.error || '开启语音，边答题边聊天。没有麦克风也没关系，可以只听别人说。' }}
      </p>
      <button type="button" class="btn btn-sm" :disabled="voice.connecting" @click="voice.enable()">
        <span v-if="voice.connecting" class="spinner" />
        {{ voice.connecting ? '正在开启…' : '开启语音' }}
      </button>
    </div>

    <template v-else>
      <div class="voice-status-line">
        <span><i class="dot" :class="voice.mode" /> {{ voice.statusLabel }}</span>
        <span v-if="voice.listeningOnly" class="listen-hint">
          {{ voice.micWarning || '没有可用的麦克风，当前只能听' }}
        </span>
        <span v-if="voice.fallbackNotice" class="fallback">{{ voice.fallbackNotice }}</span>
      </div>

      <div class="participants">
        <div
          v-for="p in voicePlayers"
          :key="p.userId"
          class="participant"
          :class="{ speaking: p.level > 0.08, self: p.isSelf }"
        >
          <PlayerAvatar
            :id="p.userId"
            :nickname="p.nickname"
            :avatar="p.avatar"
            :size="34"
            :speaking="p.level > 0.08"
            :muted="p.isSelf && voice.localMuted"
          />
          <div class="p-info">
            <span class="p-name">{{ p.nickname }}<em v-if="p.isSelf">（我）</em></span>
            <span class="p-mode">{{ p.mode === 'relay' ? '服务器中转' : 'P2P 直连' }}</span>
          </div>
          <span class="level" aria-hidden="true">
            <i :style="{ height: `${Math.max(3, p.level * 18)}px` }" />
            <i :style="{ height: `${Math.max(3, p.level * 14 + 2)}px` }" />
            <i :style="{ height: `${Math.max(3, p.level * 20)}px` }" />
          </span>
        </div>
        <div v-if="!voicePlayers.length" class="no-voice">等待其他玩家开启麦克风…</div>
      </div>

      <div class="voice-actions">
        <button
          v-if="!voice.listeningOnly"
          type="button"
          class="voice-action"
          :class="{ active: voice.localMuted }"
          @click="voice.toggleMute()"
        >
          {{ voice.localMuted ? '取消静音' : '静音' }}
        </button>
        <span v-else class="listen-badge">只听模式</span>
        <button
          v-if="voice.mode === 'p2p'"
          type="button"
          class="voice-action"
          title="立即切换为服务器中转"
          @click="voice.switchToRelay('已手动切换服务器中转', true)"
        >
          切换中转
        </button>
        <button
          v-else
          type="button"
          class="voice-action"
          title="重新尝试点对点直连"
          @click="voice.switchToP2P()"
        >
          重试 P2P
        </button>
        <button type="button" class="voice-action danger" @click="voice.disable()">关闭</button>
      </div>
    </template>
  </section>
</template>

<style scoped>
.voice-panel {
  padding: 1rem;
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  background:
    radial-gradient(circle at 100% 0%, rgba(54, 103, 96, 0.12), transparent 55%),
    rgba(8, 13, 22, 0.55);
}

.voice-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.voice-title {
  display: flex;
  align-items: center;
  gap: 0.65rem;
}

.voice-title strong {
  display: block;
  font-family: var(--font-display);
  font-size: 0.88rem;
  letter-spacing: 0.08em;
}

.voice-sub {
  display: block;
  margin-top: 0.15rem;
  color: var(--muted);
  font-size: 0.6rem;
}

.mic-glyph {
  width: 34px;
  height: 34px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--muted);
  border: 1px solid var(--border);
  background: rgba(255, 255, 255, 0.02);
  transition: all 0.2s ease;
}

.mic-glyph.on {
  color: var(--jade);
  border-color: rgba(105, 198, 164, 0.35);
  background: rgba(105, 198, 164, 0.08);
}

.mic-glyph.active {
  box-shadow:
    0 0 0 4px rgba(105, 198, 164, 0.1),
    0 0 18px rgba(105, 198, 164, 0.25);
}

.voice-off {
  margin-top: 0.8rem;
}

.voice-off p {
  margin: 0 0 0.8rem;
  color: var(--text-soft);
  font-size: 0.74rem;
  line-height: 1.65;
}

.voice-status-line {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
  margin-top: 0.7rem;
  color: var(--muted);
  font-size: 0.67rem;
}

.fallback {
  color: var(--gold-dim);
}

.listen-hint {
  color: #9a7b47;
  line-height: 1.5;
}

.listen-badge {
  padding: 0.3rem 0.6rem;
  border-radius: 999px;
  background: #fff7e7;
  color: #a3782b;
  font-size: 0.6rem;
  font-weight: 700;
}

.dot {
  display: inline-block;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--jade);
  margin-right: 0.35rem;
}

.dot.relay {
  background: var(--gold);
}

.participants {
  display: flex;
  flex-direction: column;
  gap: 0.42rem;
  margin-top: 0.7rem;
}

.participant {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.38rem 0.42rem;
  border-radius: 9px;
  transition: background 0.2s ease;
}

.participant.speaking {
  background: rgba(105, 198, 164, 0.055);
}

.p-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.p-name {
  font-size: 0.72rem;
  color: var(--text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.p-name em {
  font-style: normal;
  color: var(--gold-dim);
  font-size: 0.6rem;
}

.p-mode {
  color: var(--muted);
  font-size: 0.58rem;
}

.level {
  display: flex;
  align-items: center;
  gap: 2px;
  height: 20px;
}

.level i {
  width: 2px;
  min-height: 3px;
  background: var(--jade);
  opacity: 0.55;
  border-radius: 2px;
  transition: height 0.12s linear;
}

.no-voice {
  padding: 0.8rem 0.3rem;
  color: var(--muted);
  font-size: 0.68rem;
  text-align: center;
}

.voice-actions {
  display: flex;
  gap: 0.4rem;
  flex-wrap: wrap;
  margin-top: 0.75rem;
  padding-top: 0.7rem;
  border-top: 1px solid var(--border);
}

.voice-action {
  padding: 0.32rem 0.6rem;
  border-radius: 999px;
  border: 1px solid var(--border);
  color: var(--text-soft);
  font-size: 0.62rem;
  transition: all 0.2s ease;
}

.voice-action:hover {
  border-color: var(--border-strong);
  color: var(--gold-bright);
}

.voice-action.active {
  border-color: rgba(105, 198, 164, 0.35);
  color: var(--jade);
}

.voice-action.danger:hover {
  border-color: rgba(226, 107, 91, 0.35);
  color: #ffb3a7;
}
</style>
