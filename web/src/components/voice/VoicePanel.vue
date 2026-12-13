<script setup lang="ts">
import { computed } from 'vue'
import { useVoiceStore } from '@/stores/voice'
import { useRoomStore } from '@/stores/room'
import { useAuthStore } from '@/stores/auth'
import PlayerAvatar from '../user/PlayerAvatar.vue'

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

<style scoped src="../../styles/components/VoicePanel.css"></style>
