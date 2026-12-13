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

<style scoped src="../../styles/components/SealLogo.css"></style>
