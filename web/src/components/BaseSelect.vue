<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'

type SelectValue = string | number
interface SelectOption {
  value: SelectValue
  label: string
  hint?: string
  disabled?: boolean
}

const props = withDefaults(
  defineProps<{
    modelValue: SelectValue
    options: SelectOption[]
    placeholder?: string
    disabled?: boolean
    ariaLabel?: string
    size?: 'sm' | 'md'
    theme?: 'light' | 'dark'
  }>(),
  {
    placeholder: '请选择',
    disabled: false,
    ariaLabel: '下拉选择',
    size: 'md',
    theme: 'light',
  },
)

const emit = defineEmits<{
  'update:modelValue': [value: SelectValue]
  change: [value: SelectValue]
}>()

const root = ref<HTMLElement | null>(null)
const list = ref<HTMLElement | null>(null)
const open = ref(false)
const activeIndex = ref(-1)

const selected = computed(() => props.options.find((item) => item.value === props.modelValue))
const enabledIndexes = computed(() =>
  props.options.map((item, index) => (item.disabled ? -1 : index)).filter((index) => index >= 0),
)

function toggle() {
  if (props.disabled) return
  if (open.value) close()
  else openMenu()
}

function openMenu() {
  if (props.disabled) return
  open.value = true
  const current = props.options.findIndex((item) => item.value === props.modelValue)
  activeIndex.value = current >= 0 ? current : (enabledIndexes.value[0] ?? -1)
  void nextTick(() => {
    const el = list.value?.querySelector<HTMLElement>(`[data-index="${activeIndex.value}"]`)
    el?.scrollIntoView({ block: 'nearest' })
  })
}

function close() {
  open.value = false
}

function choose(index: number) {
  const item = props.options[index]
  if (!item || item.disabled) return
  emit('update:modelValue', item.value)
  emit('change', item.value)
  close()
}

function move(step: number) {
  if (!open.value) {
    openMenu()
    return
  }
  const order = enabledIndexes.value
  if (!order.length) return
  const at = order.indexOf(activeIndex.value)
  const next =
    at < 0 ? (step > 0 ? 0 : order.length - 1) : (at + step + order.length) % order.length
  const target = order[next]
  if (target === undefined) return
  activeIndex.value = target
  void nextTick(() => {
    list.value
      ?.querySelector<HTMLElement>(`[data-index="${activeIndex.value}"]`)
      ?.scrollIntoView({ block: 'nearest' })
  })
}

function onKeydown(event: KeyboardEvent) {
  if (props.disabled) return
  switch (event.key) {
    case 'ArrowDown':
      event.preventDefault()
      move(1)
      break
    case 'ArrowUp':
      event.preventDefault()
      move(-1)
      break
    case 'Enter':
    case ' ':
      event.preventDefault()
      if (open.value) choose(activeIndex.value)
      else openMenu()
      break
    case 'Escape':
      event.preventDefault()
      close()
      break
    case 'Home':
      if (open.value) {
        event.preventDefault()
        activeIndex.value = enabledIndexes.value[0] ?? -1
      }
      break
    case 'End':
      if (open.value) {
        event.preventDefault()
        activeIndex.value = enabledIndexes.value[enabledIndexes.value.length - 1] ?? -1
      }
      break
  }
}

function onDocumentPointerDown(event: PointerEvent) {
  if (root.value && !root.value.contains(event.target as Node)) close()
}

watch(
  () => props.disabled,
  (disabled) => {
    if (disabled) close()
  },
)

onMounted(() => document.addEventListener('pointerdown', onDocumentPointerDown))
onBeforeUnmount(() => document.removeEventListener('pointerdown', onDocumentPointerDown))
</script>

<template>
  <div
    ref="root"
    class="base-select"
    :class="[`size-${size}`, `theme-${theme}`, { open, disabled }]"
  >
    <button
      type="button"
      class="select-trigger"
      role="combobox"
      :aria-label="ariaLabel"
      :aria-expanded="open"
      aria-haspopup="listbox"
      :disabled="disabled"
      @click="toggle"
      @keydown="onKeydown"
    >
      <span class="select-value" :class="{ placeholder: !selected }">
        {{ selected?.label || placeholder }}
      </span>
      <span class="select-chevron" aria-hidden="true">⌄</span>
    </button>

    <Transition name="select-pop">
      <div v-if="open" ref="list" class="select-popover" role="listbox">
        <button
          v-for="(item, index) in options"
          :key="`${item.value}`"
          type="button"
          class="select-option"
          :class="{
            active: index === activeIndex,
            selected: item.value === modelValue,
            disabled: item.disabled,
          }"
          :data-index="index"
          role="option"
          :aria-selected="item.value === modelValue"
          :disabled="item.disabled"
          @pointerenter="activeIndex = index"
          @click="choose(index)"
        >
          <span class="option-label">{{ item.label }}</span>
          <small v-if="item.hint">{{ item.hint }}</small>
          <span v-if="item.value === modelValue" class="option-check">✓</span>
        </button>
        <div v-if="!options.length" class="select-empty">暂无选项</div>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.base-select {
  position: relative;
  width: 100%;
  min-width: 0;
}

.select-trigger {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
  padding: 0.62rem 0.72rem;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.35);
  color: var(--text);
  font-size: 0.74rem;
  text-align: left;
  transition:
    border-color 0.16s ease,
    background 0.16s ease;
}

.size-sm .select-trigger {
  padding: 0.45rem 0.55rem;
  font-size: 0.66rem;
}

.select-trigger:hover,
.base-select.open .select-trigger {
  border-color: var(--border-strong);
  background: rgba(18, 163, 124, 0.06);
}

.select-trigger:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.theme-dark .select-trigger {
  color: #d5e4da;
  border-color: rgba(255, 255, 255, 0.14);
  background: rgba(255, 255, 255, 0.035);
}

.theme-dark .select-trigger:hover,
.theme-dark.base-select.open .select-trigger {
  border-color: rgba(125, 227, 193, 0.55);
  background: rgba(18, 163, 124, 0.12);
}

.theme-dark .select-value.placeholder {
  color: #8fa79a;
}

.theme-dark .select-chevron {
  color: #7de3c1;
}

.select-value {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.select-value.placeholder {
  color: var(--muted);
}

.select-chevron {
  flex: none;
  color: var(--gold-dim);
  font-size: 0.85rem;
  line-height: 1;
  transition: transform 0.16s ease;
}

.base-select.open .select-chevron {
  transform: rotate(180deg);
}

.select-popover {
  position: absolute;
  z-index: 80;
  top: calc(100% + 6px);
  left: 0;
  right: 0;
  max-height: 260px;
  overflow-y: auto;
  padding: 4px;
  border: 1px solid var(--border-strong);
  border-radius: 10px;
  background: #111b2a;
  box-shadow: 0 16px 34px rgba(0, 0, 0, 0.35);
}

.select-option {
  position: relative;
  width: 100%;
  display: flex;
  align-items: center;
  gap: 0.4rem;
  padding: 0.52rem 0.55rem;
  border-radius: 6px;
  color: #d5e4da;
  font-size: 0.72rem;
  text-align: left;
}

.select-option.active {
  background: rgba(18, 163, 124, 0.22);
  color: #ffffff;
}

.select-option.selected {
  color: #7de3c1;
}

.select-option.disabled {
  opacity: 0.38;
}

.option-label {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.select-option small {
  margin-left: auto;
  color: #8fa79a;
  font-size: 0.55rem;
}

.option-check {
  flex: none;
  color: #7de3c1;
  font-size: 0.7rem;
}

.select-empty {
  padding: 0.8rem;
  color: #8fa79a;
  font-size: 0.66rem;
  text-align: center;
}

.select-pop-enter-active,
.select-pop-leave-active {
  transition:
    opacity 0.12s ease,
    transform 0.12s ease;
}

.select-pop-enter-from,
.select-pop-leave-to {
  opacity: 0;
  transform: translateY(-3px);
}
</style>
