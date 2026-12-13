<script setup lang="ts">
import SealLogo from '@/components/user/SealLogo.vue'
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

<style scoped src="../../styles/views/NotFoundView.css"></style>
