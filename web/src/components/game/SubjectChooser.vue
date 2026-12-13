<script setup lang="ts">
import { computed } from 'vue'
import type { Subject } from '@/types'
import BaseSelect from '@/components/common/BaseSelect.vue'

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

<style scoped src="../../styles/components/SubjectChooser.css"></style>
