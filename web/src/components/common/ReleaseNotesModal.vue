<script setup lang="ts">
import BaseModal from './BaseModal.vue'
import type { ReleaseNote } from '@/types'

withDefaults(
  defineProps<{
    open: boolean
    releases: ReleaseNote[]
    current?: string
  }>(),
  { current: '' },
)
const emit = defineEmits<{ close: [] }>()

function formatDate(value: string) {
  if (!value) return ''
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleDateString('zh-CN')
}
</script>

<template>
  <BaseModal :open="open" title="功能更新" width="680px" @close="emit('close')">
    <div class="release-current">
      <span>当前构建</span>
      <b>{{ current || 'dev' }}</b>
    </div>
    <div class="release-list">
      <article v-for="(note, index) in releases" :key="note.hash" class="release-item">
        <span v-if="index === 0" class="release-new">最新</span>
        <div class="release-head">
          <b>{{ note.subject }}</b>
          <span class="release-hash">{{ note.short }}</span>
          <small>{{ formatDate(note.date) }}</small>
        </div>
        <p v-if="note.body">{{ note.body }}</p>
      </article>
    </div>
    <template #footer>
      <button type="button" class="btn" @click="emit('close')">知道了</button>
    </template>
  </BaseModal>
</template>

<style scoped src="../../styles/components/ReleaseNotesModal.css"></style>
