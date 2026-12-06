<script setup lang="ts">
import SealLogo from '@/components/SealLogo.vue'
</script>

<template>
  <div class="page notfound-page">
    <div class="notfound panel">
      <SealLogo :size="56" :show-text="false" />
      <span class="big-mark">迷</span>
      <h1>页面走丢了</h1>
      <p>这个页面可能搬走了，回首页继续答题吧。</p>
      <RouterLink to="/" class="btn">返回房间</RouterLink>
    </div>
  </div>
</template>

<style scoped>
.notfound-page {
  display: grid;
  place-items: center;
  min-height: 100vh;
  padding-top: var(--header-h);
}

.notfound {
  width: min(460px, calc(100vw - 2rem));
  padding: 2.5rem;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.8rem;
}

.big-mark {
  font-family: var(--font-display);
  font-size: 5rem;
  color: rgba(18, 163, 124, 0.18);
  line-height: 1;
}

h1 {
  margin: 0;
  font-family: var(--font-display);
  font-size: 1.5rem;
  font-weight: 500;
  letter-spacing: 0.08em;
}

p {
  margin: 0 0 0.5rem;
  color: var(--muted);
  font-size: 0.72rem;
  line-height: 1.7;
}
</style>
