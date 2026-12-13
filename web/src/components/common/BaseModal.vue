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

<style scoped src="../../styles/components/BaseModal.css"></style>
