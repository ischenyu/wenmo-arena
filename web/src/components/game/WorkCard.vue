<script setup lang="ts">
import type { Work } from '@/types'

defineProps<{ work: Work; index?: number }>()
defineEmits<{ select: [work: Work] }>()
</script>

<template>
  <article class="work-card" @click="$emit('select', work)">
    <div class="card-top">
      <span class="card-book">{{ work.book || '未分册' }}</span>
      <span class="card-count">{{ work.questionCount }} 题</span>
    </div>
    <h3>{{ work.title }}</h3>
    <p class="card-desc">{{ work.description || work.unit || '课本篇目 · 随堂练习' }}</p>
    <div class="card-foot">
      <span class="difficulty" :title="`难度 ${work.difficulty}/3`">
        <i v-for="n in 3" :key="n" :class="{ lit: n <= work.difficulty }" />
      </span>
      <span class="card-arrow">查看 <b>→</b></span>
    </div>
    <span v-if="index !== undefined" class="card-index">{{
      String(index + 1).padStart(2, '0')
    }}</span>
  </article>
</template>

<style scoped src="../../styles/components/WorkCard.css"></style>
