<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(defineProps<{ active: boolean; count?: number }>(), { count: 70 })

const colors = ['#20bd95', '#7fe6c6', '#ff9f7e', '#ffd166', '#8db9ff', '#ffffff']
const pieces = computed(() =>
  Array.from({ length: props.count }, (_, i) => ({
    id: i,
    left: Math.random() * 100,
    delay: Math.random() * 1.2,
    duration: 3.2 + Math.random() * 3.2,
    drift: `${(Math.random() - 0.5) * 280}px`,
    color: colors[i % colors.length],
    size: 5 + Math.random() * 7,
    round: Math.random() > 0.55,
    rotate: Math.random() * 360,
  })),
)
</script>

<template>
  <div v-if="active" class="confetti" aria-hidden="true">
    <span
      v-for="piece in pieces"
      :key="piece.id"
      class="piece"
      :style="{
        left: `${piece.left}%`,
        animationDelay: `${piece.delay}s`,
        animationDuration: `${piece.duration}s`,
        '--drift': piece.drift,
        background: piece.color,
        width: `${piece.size}px`,
        height: `${piece.round ? piece.size : piece.size * 2.4}px`,
        borderRadius: piece.round ? '50%' : '1px',
        transform: `rotate(${piece.rotate}deg)`,
      }"
    />
  </div>
</template>

<style scoped>
.confetti {
  position: fixed;
  inset: 0;
  z-index: 9500;
  pointer-events: none;
  overflow: hidden;
}

.piece {
  position: absolute;
  top: -10vh;
  animation: confetti-fall linear forwards;
  opacity: 0.9;
}
</style>
