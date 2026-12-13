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

<style scoped src="../../styles/components/MusicPlayer.css"></style>
