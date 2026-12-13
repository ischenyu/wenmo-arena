<script setup lang="ts">
defineProps<{
  items: Array<{ key: string; mark: string; label: string; desc: string; unlocked: boolean }>
}>()
</script>

<template>
  <div class="achievements panel-flat">
    <div class="side-title">
      <span>成就徽章</span>
      <small>{{ items.filter((item) => item.unlocked).length }} / {{ items.length }}</small>
    </div>
    <div class="badge-grid">
      <div
        v-for="badge in items"
        :key="badge.key"
        class="badge"
        :class="{ locked: !badge.unlocked }"
      >
        <span class="badge-mark">{{ badge.mark }}</span>
        <div>
          <strong>{{ badge.label }}</strong>
          <small>{{ badge.desc }}</small>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped src="../../../styles/features/profile/AchievementsPanel.css"></style>
