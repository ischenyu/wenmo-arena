<script setup lang="ts">
import { onBeforeUnmount, onMounted, watch } from 'vue'

const props = withDefaults(
  defineProps<{
    open: boolean
    title?: string
    width?: string
    closable?: boolean
  }>(),
  { title: '', width: '560px', closable: true },
)

const emit = defineEmits<{ close: [] }>()

function close() {
  if (props.closable) emit('close')
}

function onKey(event: KeyboardEvent) {
  if (event.key === 'Escape' && props.open) close()
}

watch(
  () => props.open,
  (open) => {
    document.body.style.overflow = open ? 'hidden' : ''
  },
)

onMounted(() => document.addEventListener('keydown', onKey))
onBeforeUnmount(() => {
  document.removeEventListener('keydown', onKey)
  document.body.style.overflow = ''
})
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div v-if="open" class="modal-mask" @click.self="close">
        <div class="modal-panel panel" :style="{ width }" role="dialog" aria-modal="true">
          <div class="modal-head">
            <div>
              <span class="eyebrow">语文大比拼</span>
              <h3 v-if="title">{{ title }}</h3>
            </div>
            <button
              v-if="closable"
              type="button"
              class="icon-btn close"
              aria-label="关闭"
              @click="close"
            >
              ×
            </button>
          </div>
          <div class="modal-body">
            <slot />
          </div>
          <div v-if="$slots.footer" class="modal-foot">
            <slot name="footer" />
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.modal-mask {
  position: fixed;
  inset: 0;
  z-index: 9000;
  display: grid;
  place-items: center;
  padding: 1rem;
  background: rgba(2, 5, 10, 0.72);
  backdrop-filter: blur(10px);
}

.modal-panel {
  max-width: 100%;
  max-height: calc(100vh - 2rem);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: linear-gradient(155deg, rgba(24, 34, 54, 0.9), rgba(8, 13, 22, 0.96)), var(--ink-900);
  box-shadow: var(--shadow-lg);
}

.modal-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  padding: 1.35rem 1.5rem 1rem;
  border-bottom: 1px solid var(--border);
}

.modal-head h3 {
  margin: 0.3rem 0 0;
  font-family: var(--font-display);
  font-size: 1.3rem;
  font-weight: 600;
  letter-spacing: 0.06em;
}

.close {
  font-size: 1.15rem;
}

.modal-body {
  padding: 1.3rem 1.5rem;
  overflow-y: auto;
}

.modal-foot {
  display: flex;
  justify-content: flex-end;
  gap: 0.7rem;
  padding: 1rem 1.5rem 1.35rem;
  border-top: 1px solid var(--border);
}

.modal-enter-active,
.modal-leave-active {
  transition: opacity 0.25s ease;
}

.modal-enter-active .modal-panel,
.modal-leave-active .modal-panel {
  transition:
    transform 0.3s cubic-bezier(0.2, 0.8, 0.3, 1),
    opacity 0.25s ease;
}

.modal-enter-from,
.modal-leave-to {
  opacity: 0;
}

.modal-enter-from .modal-panel,
.modal-leave-to .modal-panel {
  opacity: 0;
  transform: translateY(18px) scale(0.97);
}

@media (max-width: 600px) {
  .modal-mask {
    padding: 0;
    align-items: end;
  }

  .modal-panel {
    width: 100% !important;
    max-height: 92vh;
    border-radius: 22px 22px 0 0;
  }
}
</style>
