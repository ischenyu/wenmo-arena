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

<style scoped src="../../styles/components/ToastStack.css"></style>
