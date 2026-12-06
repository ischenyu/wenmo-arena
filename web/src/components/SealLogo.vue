<script setup lang="ts">
withDefaults(
  defineProps<{
    size?: number
    showText?: boolean
    text?: string
    subtitle?: string
  }>(),
  { size: 44, showText: true, text: '语文大比拼', subtitle: '一起答题' },
)
</script>

<template>
  <div class="brand">
    <div class="logo-mark" :style="{ width: `${size}px`, height: `${size}px` }" aria-hidden="true">
      <span class="logo-char" :style="{ fontSize: `${size * 0.46}px` }">语</span>
      <i class="logo-spark" />
    </div>
    <div v-if="showText" class="brand-copy">
      <span class="brand-name">{{ text }}</span>
      <span class="brand-sub">{{ subtitle }}</span>
    </div>
  </div>
</template>

<style scoped>
.brand {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  user-select: none;
}

.logo-mark {
  position: relative;
  display: grid;
  place-items: center;
  border-radius: 13px;
  color: #ffffff;
  background: linear-gradient(140deg, #37d4a8 0%, #12a37c 55%, #087f63 100%);
  border: 1px solid rgba(255, 255, 255, 0.38);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.4),
    0 8px 20px rgba(11, 148, 116, 0.26);
  transform: rotate(-3deg);
  overflow: hidden;
}

.logo-mark::after {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(135deg, rgba(255, 255, 255, 0.28), transparent 45%);
  pointer-events: none;
}

.logo-char {
  position: relative;
  z-index: 1;
  font-family: var(--font-display);
  font-weight: 800;
  line-height: 1;
  text-shadow: 0 2px 5px rgba(0, 80, 58, 0.24);
}

.logo-spark {
  position: absolute;
  top: 6px;
  right: 6px;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #ffd86b;
  box-shadow: 0 0 0 2px rgba(255, 216, 107, 0.22);
}

.brand-copy {
  display: flex;
  flex-direction: column;
  line-height: 1;
  gap: 0.3rem;
}

.brand-name {
  font-family: var(--font-display);
  font-size: 1.15rem;
  font-weight: 800;
  letter-spacing: 0.02em;
  color: var(--text);
}

.brand-sub {
  font-size: 0.48rem;
  letter-spacing: 0.18em;
  color: var(--muted);
  font-weight: 700;
}

@media (max-width: 520px) {
  .brand-name {
    font-size: 1rem;
  }

  .brand-sub {
    display: none;
  }
}
</style>
