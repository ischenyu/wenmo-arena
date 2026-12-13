<script setup lang="ts">
import type { MatchHistory } from '@/types'

withDefaults(
  defineProps<{
    items: MatchHistory[]
    loading?: boolean
    showMode?: boolean
    emptyTitle?: string
    emptyText?: string
    emptyTo?: string
    emptyAction?: string
  }>(),
  {
    loading: false,
    showMode: false,
    emptyTitle: '尚无对局记录',
    emptyText: '开一局，记录你的第一次答题。',
    emptyTo: '',
    emptyAction: '',
  },
)

function formatDate(value: string) {
  return new Date(value).toLocaleString('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  })
}

function modeLabel(item: MatchHistory) {
  return item.roomCode.startsWith('F2F-') ? '面对面' : '联机'
}
</script>

<template>
  <div class="history-block">
    <div v-if="loading" class="history-loading"><span class="spinner" /> 正在检索旧局…</div>
    <div v-else-if="items.length" class="history-list">
      <div v-for="item in items" :key="item.id" class="history-row">
        <div class="history-date">
          <span>{{ formatDate(item.endedAt).split(' ')[0] }}</span>
          <small>{{ formatDate(item.endedAt).split(' ')[1] }}</small>
        </div>
        <div class="history-room">
          <span class="room-tag">{{ item.roomCode }}</span>
          <small>
            <template v-if="showMode">{{ modeLabel(item) }} · </template>
            {{ item.players }} 人 · {{ item.questionCount }} 题
          </small>
        </div>
        <div class="history-correct">
          <span>答对 {{ item.correctCount }}</span>
          <small>/ {{ item.questionCount }}</small>
        </div>
        <div class="history-rank" :class="`rank-${Math.min(item.rank, 4)}`">
          <b>#{{ item.rank }}</b>
          <small>{{ item.rank === 1 ? '第一' : item.rank <= 3 ? '上榜' : '完赛' }}</small>
        </div>
        <div class="history-score">{{ item.score }}<small> 分</small></div>
      </div>
    </div>
    <div v-else class="empty">
      <span class="empty-mark">局</span>
      <div>
        <strong>{{ emptyTitle }}</strong>
        <p>{{ emptyText }}</p>
      </div>
      <RouterLink v-if="emptyTo" :to="emptyTo" class="btn btn-sm">{{ emptyAction }}</RouterLink>
    </div>
  </div>
</template>

<style scoped src="../../../styles/features/profile/MatchHistoryList.css"></style>
