<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  musicEnabled,
  musicPlaying,
  musicVolume,
  setVolume,
  toggleMusic,
  currentTrack,
} from '@/lib/music'
import { sfx, sfxEnabled } from '@/lib/sfx'

const expanded = ref(false)
const label = computed(() =>
  musicEnabled.value ? (currentTrack.value === 'game' ? '答题时间' : '轻松模式') : '音乐已关',
)

function onVolume(event: Event) {
  setVolume(Number((event.target as HTMLInputElement).value) / 100)
}
</script>

<template>
  <div class="music-dock" :class="{ expanded }">
    <div v-if="expanded" class="volume-pop panel">
      <span class="vol-label">音量</span>
      <input
        type="range"
        min="0"
        max="100"
        :value="Math.round(musicVolume * 100)"
        aria-label="音乐音量"
        @input="onVolume"
      />
      <button type="button" class="sfx-toggle" :class="{ on: sfxEnabled }" @click="sfx.toggle()">
        音效 {{ sfxEnabled ? '开' : '关' }}
      </button>
    </div>
    <div class="dock-inner panel">
      <button
        type="button"
        class="music-btn"
        :class="{ playing: musicPlaying && musicEnabled }"
        :title="musicEnabled ? '暂停音乐' : '播放音乐'"
        @click="toggleMusic"
      >
        <span class="disc">
          <i />
        </span>
        <span class="bars" aria-hidden="true"><i /><i /><i /><i /></span>
      </button>
      <button type="button" class="track-info" @click="expanded = !expanded">
        <span class="track-name">{{ label }}</span>
        <span class="track-state">{{
          musicEnabled ? (musicPlaying ? '播放中' : '点一下播放') : '已关闭'
        }}</span>
      </button>
      <button
        type="button"
        class="expand-btn"
        :aria-expanded="expanded"
        @click="expanded = !expanded"
      >
        {{ expanded ? '×' : '♪' }}
      </button>
    </div>
  </div>
</template>

<style scoped>
.music-dock {
  position: fixed;
  z-index: 500;
  left: 20px;
  bottom: 18px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.5rem;
}

.dock-inner {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  padding: 0.42rem 0.55rem;
  border-radius: 999px;
  background: rgba(10, 15, 25, 0.8);
  backdrop-filter: blur(16px);
  box-shadow: 0 12px 34px rgba(0, 0, 0, 0.32);
}

.music-btn {
  display: flex;
  align-items: center;
  gap: 0.42rem;
  padding: 0;
}

.disc {
  position: relative;
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  border: 1px solid rgba(18, 163, 124, 0.32);
  background:
    repeating-radial-gradient(
      circle at center,
      transparent 0 3px,
      rgba(18, 163, 124, 0.08) 3px 4px
    ),
    radial-gradient(circle at center, #2f2417 0 22%, #0a0d13 24% 100%);
}

.disc i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--gold);
  box-shadow: 0 0 8px rgba(18, 163, 124, 0.6);
}

.music-btn.playing .disc {
  animation: spin 7s linear infinite;
}

.bars {
  display: flex;
  align-items: flex-end;
  gap: 2px;
  height: 13px;
}

.bars i {
  width: 2px;
  height: 5px;
  background: var(--gold-dim);
  border-radius: 2px;
  transition: height 0.2s;
}

.music-btn.playing .bars i {
  animation: eq 1.1s ease-in-out infinite;
  background: var(--gold);
}

.music-btn.playing .bars i:nth-child(2) {
  animation-delay: -0.3s;
}

.music-btn.playing .bars i:nth-child(3) {
  animation-delay: -0.6s;
}

.music-btn.playing .bars i:nth-child(4) {
  animation-delay: -0.15s;
}

.track-info {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  line-height: 1.25;
  padding-right: 0.2rem;
}

.track-name {
  font-family: var(--font-display);
  font-size: 0.72rem;
  color: var(--paper);
  letter-spacing: 0.06em;
}

.track-state {
  font-size: 0.56rem;
  color: var(--muted);
  letter-spacing: 0.08em;
}

.expand-btn {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  color: var(--gold-dim);
  font-size: 0.72rem;
}

.expand-btn:hover {
  color: var(--gold-bright);
  background: rgba(18, 163, 124, 0.08);
}

.volume-pop {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  padding: 0.55rem 0.75rem;
  border-radius: 14px;
  background: rgba(10, 15, 25, 0.9);
  backdrop-filter: blur(16px);
}

.vol-label {
  font-size: 0.68rem;
  color: var(--text-soft);
}

.volume-pop input {
  width: 92px;
  padding: 0;
  height: 3px;
  accent-color: var(--gold);
  background: rgba(18, 163, 124, 0.2);
  border: 0;
}

.sfx-toggle {
  color: var(--muted);
  font-size: 0.64rem;
  white-space: nowrap;
}

.sfx-toggle.on {
  color: var(--gold);
}

@keyframes eq {
  0%,
  100% {
    height: 4px;
  }
  50% {
    height: 13px;
  }
}

@media (max-width: 700px) {
  .music-dock {
    left: 10px;
    bottom: 10px;
  }

  .track-info {
    display: none;
  }

  .volume-pop {
    display: none;
  }
}
</style>
