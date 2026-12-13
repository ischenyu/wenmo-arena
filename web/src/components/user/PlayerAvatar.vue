<script setup lang="ts">
import { assetURL } from '@/config/server'
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    id?: number
    nickname?: string
    avatar?: string
    size?: number
    online?: boolean
    speaking?: boolean
    muted?: boolean
    ring?: boolean
  }>(),
  {
    id: 0,
    nickname: '客',
    avatar: '',
    size: 44,
    online: true,
    speaking: false,
    muted: false,
    ring: true,
  },
)

// 只允许显示本地上传的头像，避免历史外链或恶意 URL 被加载。
const image = computed(() => {
  const value = (props.avatar || '').trim()
  return value.startsWith('/uploads/avatars/') ? assetURL(value) : ''
})

const initial = computed(() => {
  const name = (props.nickname || '客').trim()
  return name.slice(0, 1)
})

const hue = computed(() => (props.id * 47 + 168) % 360)

const style = computed(() => ({
  width: `${props.size}px`,
  height: `${props.size}px`,
  fontSize: `${Math.max(12, props.size * 0.38)}px`,
  '--avatar-hue': String(hue.value),
}))
</script>

<template>
  <div
    class="avatar-wrap"
    :class="{ speaking, muted, 'has-ring': ring }"
    :style="{ width: `${size}px`, height: `${size}px` }"
  >
    <div class="avatar" :style="style">
      <img v-if="image" :src="image" alt="" />
      <span v-else class="initial">{{ initial }}</span>
    </div>
    <span v-if="!online" class="online-dot offline" title="离线" />
    <span v-else-if="ring" class="online-dot" title="在线" />
    <span v-if="speaking" class="speak-ring" />
    <span v-if="muted" class="muted-badge">静</span>
  </div>
</template>

<style scoped src="../../styles/components/PlayerAvatar.css"></style>
