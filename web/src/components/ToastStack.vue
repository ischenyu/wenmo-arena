<script setup lang="ts">
import { useUIStore } from '@/stores/ui'

const ui = useUIStore()
</script>

<template>
  <Teleport to="body">
    <div class="toast-stack" aria-live="polite">
      <TransitionGroup name="toast">
        <div
          v-for="item in ui.toasts"
          :key="item.id"
          class="toast"
          :class="item.level"
          @click="ui.dismiss(item.id)"
        >
          <span class="toast-mark">
            {{
              item.level === 'success'
                ? '成'
                : item.level === 'error'
                  ? '误'
                  : item.level === 'warning'
                    ? '慎'
                    : '告'
            }}
          </span>
          <span class="toast-text">{{ item.message }}</span>
          <button type="button" class="toast-close" aria-label="关闭">×</button>
        </div>
      </TransitionGroup>
    </div>
  </Teleport>
</template>

<style scoped>
.toast-stack {
  position: fixed;
  z-index: 10000;
  top: calc(var(--header-h) + 18px);
  right: 20px;
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
  width: min(360px, calc(100vw - 32px));
  pointer-events: none;
}

.toast {
  pointer-events: auto;
  display: flex;
  align-items: center;
  gap: 0.7rem;
  padding: 0.8rem 0.9rem;
  border-radius: 13px;
  background: rgba(12, 18, 29, 0.93);
  border: 1px solid var(--border);
  box-shadow: var(--shadow-md);
  backdrop-filter: blur(18px);
  cursor: pointer;
}

.toast-mark {
  flex: none;
  width: 26px;
  height: 26px;
  display: grid;
  place-items: center;
  border-radius: 7px;
  background: rgba(18, 163, 124, 0.1);
  border: 1px solid rgba(18, 163, 124, 0.28);
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.78rem;
}

.toast.success {
  border-color: rgba(105, 198, 164, 0.28);
}

.toast.success .toast-mark {
  color: var(--jade);
  background: rgba(105, 198, 164, 0.09);
  border-color: rgba(105, 198, 164, 0.3);
}

.toast.error {
  border-color: rgba(226, 107, 91, 0.32);
}

.toast.error .toast-mark {
  color: #ffb0a3;
  background: rgba(226, 107, 91, 0.1);
  border-color: rgba(226, 107, 91, 0.32);
}

.toast.warning .toast-mark {
  color: #ffd38e;
}

.toast-text {
  flex: 1;
  font-size: 0.8rem;
  line-height: 1.45;
  color: var(--text);
}

.toast-close {
  color: var(--muted);
  font-size: 1rem;
  padding: 0.1rem 0.2rem;
}

.toast-close:hover {
  color: var(--text);
}

.toast-enter-active,
.toast-leave-active {
  transition: all 0.3s cubic-bezier(0.2, 0.8, 0.3, 1);
}

.toast-enter-from {
  opacity: 0;
  transform: translateX(24px) scale(0.96);
}

.toast-leave-to {
  opacity: 0;
  transform: translateX(16px) scale(0.96);
}
</style>
