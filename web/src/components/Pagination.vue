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

<style scoped>
.pagination {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 0.35rem;
  margin-top: 2rem;
}

.page-btn {
  min-width: 34px;
  height: 34px;
  padding: 0 0.5rem;
  border-radius: 8px;
  border: 1px solid transparent;
  color: var(--muted);
  font-size: 0.75rem;
  transition: all 0.2s ease;
}

.page-btn:hover:not(:disabled) {
  color: var(--gold-bright);
  border-color: var(--border);
}

.page-btn.active {
  color: #17120a;
  background: linear-gradient(135deg, #20bd95, #0b9474);
  border-color: transparent;
  font-weight: 700;
}

.page-btn.arrow {
  font-size: 0.9rem;
}
</style>
