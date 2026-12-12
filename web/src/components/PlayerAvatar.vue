<script setup lang="ts">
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
  return value.startsWith('/uploads/avatars/') ? value : ''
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

<style scoped>
.avatar-wrap {
  position: relative;
  flex: none;
}

.avatar {
  width: 100%;
  height: 100%;
  display: grid;
  place-items: center;
  border-radius: 50%;
  overflow: hidden;
  border: 1px solid rgba(255, 255, 255, 0.8);
  background:
    radial-gradient(circle at 35% 25%, rgba(255, 255, 255, 0.75), transparent 48%),
    linear-gradient(145deg, hsl(var(--avatar-hue) 58% 79%), hsl(var(--avatar-hue) 48% 62%));
  color: #173b2d;
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.65),
    0 5px 14px rgba(36, 78, 55, 0.08);
}

.avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.initial {
  font-family: var(--font-display);
  font-weight: 600;
  text-shadow: 0 2px 6px rgba(0, 0, 0, 0.35);
}

.online-dot {
  position: absolute;
  right: 0;
  bottom: 2px;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: var(--jade);
  border: 2px solid #ffffff;
  box-shadow: 0 0 8px rgba(105, 198, 164, 0.65);
}

.online-dot.offline {
  background: #686b70;
  box-shadow: none;
}

.speak-ring {
  position: absolute;
  inset: -5px;
  border-radius: 50%;
  border: 1px solid rgba(105, 198, 164, 0.7);
  animation: breathing-ring 1.4s ease-out infinite;
  pointer-events: none;
}

.avatar-wrap.speaking .avatar {
  border-color: rgba(105, 198, 164, 0.8);
  box-shadow:
    0 0 0 3px rgba(105, 198, 164, 0.13),
    0 0 24px rgba(105, 198, 164, 0.2);
}

.muted-badge {
  position: absolute;
  left: -3px;
  bottom: -2px;
  width: 15px;
  height: 15px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: var(--vermilion-deep);
  color: #ffe3d7;
  font-size: 8px;
  border: 1px solid rgba(255, 255, 255, 0.15);
}
</style>
