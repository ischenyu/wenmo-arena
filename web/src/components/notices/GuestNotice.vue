<script setup lang="ts">
import { ref } from 'vue'
import { useRoute } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const hidden = ref(sessionStorage.getItem('wenmo.guest.notice') === 'off')

function close() {
  hidden.value = true
  sessionStorage.setItem('wenmo.guest.notice', 'off')
}
</script>

<template>
  <aside
    v-if="auth.isGuest && route.name !== 'login' && !route.meta.hideGuestNotice && !hidden"
    class="guest-notice panel"
  >
    <span class="guest-notice-mark">访</span>
    <div>
      <strong>访客模式</strong>
      <p>可以正常玩，但战绩、对局和练习结果不会保存。</p>
    </div>
    <RouterLink to="/login" class="guest-notice-link">登录保存</RouterLink>
    <button type="button" class="guest-notice-close" aria-label="关闭提示" @click="close">×</button>
  </aside>
</template>

<style scoped src="../../styles/components/GuestNotice.css"></style>
