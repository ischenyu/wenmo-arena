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

<style scoped>
.work-card {
  position: relative;
  padding: 1.2rem 1.25rem;
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  background: linear-gradient(155deg, rgba(29, 40, 61, 0.5), rgba(9, 14, 23, 0.6));
  cursor: pointer;
  overflow: hidden;
  transition:
    transform 0.28s cubic-bezier(0.2, 0.8, 0.3, 1),
    border-color 0.28s ease,
    box-shadow 0.28s ease;
}

.work-card::before {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(130deg, rgba(18, 163, 124, 0.07), transparent 40%);
  opacity: 0;
  transition: opacity 0.25s ease;
}

.work-card:hover {
  transform: translateY(-4px);
  border-color: var(--border-strong);
  box-shadow: 0 20px 40px rgba(0, 0, 0, 0.32);
}

.work-card:hover::before {
  opacity: 1;
}

.work-card:hover .card-arrow b {
  transform: translateX(4px);
}

.card-top,
.card-foot {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.card-book {
  color: var(--gold);
  font-size: 0.65rem;
  letter-spacing: 0.12em;
}

.card-count {
  color: var(--muted);
  font-size: 0.65rem;
}

h3 {
  position: relative;
  margin: 0.8rem 0 0.5rem;
  font-family: var(--font-display);
  font-size: 1.08rem;
  font-weight: 600;
  letter-spacing: 0.06em;
  color: var(--paper);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.card-desc {
  position: relative;
  margin: 0;
  min-height: 2.6rem;
  color: var(--muted);
  font-size: 0.7rem;
  line-height: 1.55;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.card-foot {
  margin-top: 1rem;
  padding-top: 0.75rem;
  border-top: 1px solid var(--border);
}

.difficulty {
  display: flex;
  gap: 3px;
}

.difficulty i {
  width: 12px;
  height: 3px;
  border-radius: 2px;
  background: rgba(255, 255, 255, 0.09);
}

.difficulty i.lit {
  background: var(--gold);
  box-shadow: 0 0 6px rgba(18, 163, 124, 0.3);
}

.card-arrow {
  color: var(--muted);
  font-size: 0.65rem;
}

.card-arrow b {
  display: inline-block;
  margin-left: 0.2rem;
  color: var(--gold);
  transition: transform 0.25s ease;
}

.card-index {
  position: absolute;
  right: 1rem;
  bottom: 2.4rem;
  font-family: var(--font-display);
  font-size: 2.3rem;
  color: rgba(18, 163, 124, 0.055);
  pointer-events: none;
}
</style>
