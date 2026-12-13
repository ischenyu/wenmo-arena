<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    svg?: string
    alt?: string
    compact?: boolean
  }>(),
  { svg: '', alt: '题目配图', compact: false },
)

// 用 data URL 把 SVG 当作图片渲染，脚本不会在图片上下文中执行；
// 同时保留原始矢量，缩放后仍然清晰。
const src = computed(() => {
  const raw = (props.svg || '').trim()
  return raw ? `data:image/svg+xml;charset=utf-8,${encodeURIComponent(raw)}` : ''
})
</script>

<template>
  <img
    v-if="src"
    class="question-figure"
    :class="{ compact }"
    :src="src"
    :alt="alt"
    loading="lazy"
    draggable="false"
  />
</template>

<style scoped src="../../styles/components/QuestionFigure.css"></style>
