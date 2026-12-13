<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(defineProps<{ page: number; pageSize: number; total: number }>(), {
  pageSize: 12,
})
const emit = defineEmits<{ change: [page: number] }>()

const pages = computed(() => Math.max(1, Math.ceil(props.total / props.pageSize)))
const items = computed(() => {
  const list: number[] = []
  const total = pages.value
  const start = Math.max(1, Math.min(props.page - 2, total - 4))
  const end = Math.min(total, start + 4)
  for (let i = start; i <= end; i++) list.push(i)
  return list
})

function go(page: number) {
  if (page < 1 || page > pages.value || page === props.page) return
  emit('change', page)
}
</script>

<template>
  <div v-if="pages > 1" class="pagination">
    <button type="button" class="page-btn arrow" :disabled="page <= 1" @click="go(page - 1)">
      ←
    </button>
    <button
      v-for="item in items"
      :key="item"
      type="button"
      class="page-btn"
      :class="{ active: item === page }"
      @click="go(item)"
    >
      {{ item }}
    </button>
    <button type="button" class="page-btn arrow" :disabled="page >= pages" @click="go(page + 1)">
      →
    </button>
  </div>
</template>

<style scoped src="../../styles/components/Pagination.css"></style>
