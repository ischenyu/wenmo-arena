<script setup lang="ts">
import { computed } from 'vue'
import type { Subject } from '@/types'
import BaseSelect from '@/components/BaseSelect.vue'

type SelectOption = { value: string | number; label: string; hint?: string }

const props = withDefaults(
  defineProps<{
    subjects: Subject[]
    subject: string
    maxLevel: number
    compact?: boolean
    theme?: 'light' | 'dark'
  }>(),
  { compact: false, theme: 'light' },
)

const emit = defineEmits<{
  'update:subject': [value: string]
  'update:maxLevel': [value: number]
}>()

const active = computed(() => props.subjects.find((item) => item.code === props.subject))
const levels = computed(() => active.value?.levels || [])
const levelOptions = computed<SelectOption[]>(() => [
  { value: 0, label: '全部级别', hint: '由低到高' },
  ...levels.value.map((level) => ({
    value: level.rank,
    label: level.name,
    hint: level.description,
  })),
])

function choose(code: string) {
  if (code === props.subject) return
  emit('update:subject', code)
  emit('update:maxLevel', 0)
}

function chooseLevel(value: string | number) {
  emit('update:maxLevel', Number(value))
}
</script>

<template>
  <div class="subject-chooser" :class="[`theme-${theme}`, { compact }]">
    <div class="subject-tabs">
      <button
        v-for="item in subjects"
        :key="item.code"
        type="button"
        class="subject-card"
        :class="{ active: item.code === subject }"
        @click="choose(item.code)"
      >
        <span class="subject-icon">{{ item.icon || item.name.slice(0, 1) }}</span>
        <span class="subject-copy">
          <b>{{ item.name }}</b>
          <small>{{ item.description }}</small>
        </span>
        <span v-if="item.levels.length" class="subject-level-count"
          >{{ item.levels.length }} 级</span
        >
      </button>
    </div>

    <div v-if="levels.length" class="level-row">
      <div class="level-label">
        <span>词汇级别</span>
        <small>高级别自动包含低级别</small>
      </div>
      <BaseSelect
        :model-value="maxLevel"
        :options="levelOptions"
        size="sm"
        :theme="theme"
        aria-label="选择词汇级别"
        @update:model-value="chooseLevel"
      />
    </div>
  </div>
</template>

<style scoped>
.subject-chooser {
  display: flex;
  flex-direction: column;
  gap: 0.7rem;
}

.subject-tabs {
  display: flex;
  gap: 0.55rem;
  flex-wrap: wrap;
}

.subject-card {
  position: relative;
  min-width: 150px;
  flex: 1 1 0;
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.65rem 0.7rem;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.025);
  color: var(--text-soft);
  text-align: left;
  transition:
    border-color 0.16s ease,
    background 0.16s ease;
}

.subject-card:hover {
  border-color: var(--border-strong);
  background: rgba(18, 163, 124, 0.06);
}

.subject-card.active {
  border-color: rgba(18, 163, 124, 0.5);
  background: rgba(18, 163, 124, 0.1);
  color: var(--paper);
}

.subject-icon {
  flex: none;
  width: 34px;
  height: 34px;
  display: grid;
  place-items: center;
  border-radius: 8px;
  border: 1px solid rgba(18, 163, 124, 0.22);
  background: rgba(18, 163, 124, 0.08);
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.8rem;
}

.subject-copy {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 0.1rem;
}

.subject-copy b {
  font-size: 0.76rem;
  font-weight: 600;
}

.subject-copy small {
  color: var(--muted);
  font-size: 0.54rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.subject-level-count {
  margin-left: auto;
  flex: none;
  color: var(--muted);
  font-size: 0.5rem;
}

.theme-dark .subject-card {
  color: #d5e4da;
  border-color: rgba(255, 255, 255, 0.12);
  background: rgba(255, 255, 255, 0.035);
}

.theme-dark .subject-card:hover {
  border-color: rgba(125, 227, 193, 0.45);
  background: rgba(18, 163, 124, 0.09);
}

.theme-dark .subject-card.active {
  color: #ffffff;
  border-color: rgba(125, 227, 193, 0.55);
  background: rgba(18, 163, 124, 0.16);
}

.theme-dark .subject-copy small,
.theme-dark .subject-level-count,
.theme-dark .level-label small {
  color: #8fa79a;
}

.theme-dark .level-label span {
  color: #d5e4da;
}

.level-row {
  display: flex;
  align-items: center;
  gap: 0.8rem;
  padding: 0.55rem 0.65rem;
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.02);
}

.level-label {
  flex: none;
  min-width: 96px;
}

.level-label span {
  display: block;
  color: var(--text-soft);
  font-size: 0.64rem;
}

.level-label small {
  display: block;
  margin-top: 0.1rem;
  color: var(--muted);
  font-size: 0.5rem;
}

.level-row :deep(.base-select) {
  max-width: 240px;
}

.compact .subject-tabs {
  gap: 0.35rem;
}

.compact .subject-card {
  min-width: 120px;
  flex: 1 1 0;
  padding: 0.45rem 0.5rem;
}

.compact .subject-icon {
  width: 28px;
  height: 28px;
}

.compact .subject-copy small {
  display: none;
}

.compact .level-row {
  padding: 0.4rem 0.5rem;
}

@media (max-width: 640px) {
  .subject-card {
    min-width: 0;
    flex-basis: calc(50% - 0.3rem);
  }

  .subject-level-count {
    display: none;
  }

  .level-row {
    align-items: flex-start;
    flex-direction: column;
    gap: 0.35rem;
  }

  .level-row :deep(.base-select) {
    max-width: none;
  }
}
</style>
