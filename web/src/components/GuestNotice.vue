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

<style scoped>
.guest-notice {
  position: fixed;
  right: 1rem;
  bottom: 5.2rem;
  z-index: 80;
  display: flex;
  align-items: center;
  gap: 0.6rem;
  max-width: min(400px, calc(100vw - 2rem));
  padding: 0.65rem 2rem 0.65rem 0.7rem;
  border: 1px solid rgba(236, 183, 94, 0.35);
  background: #fffdf7;
  box-shadow: 0 14px 36px rgba(58, 70, 52, 0.14);
}

.guest-notice-mark {
  flex: none;
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border-radius: 9px;
  background: #fff2d9;
  color: #b07c24;
  font-size: 0.72rem;
  font-weight: 800;
}

.guest-notice strong {
  display: block;
  color: #6f5a35;
  font-size: 0.68rem;
}

.guest-notice p {
  margin: 0.14rem 0 0;
  color: #947f5b;
  font-size: 0.6rem;
  line-height: 1.45;
}

.guest-notice-link {
  flex: none;
  color: #0f9d79;
  font-size: 0.62rem;
  font-weight: 700;
  white-space: nowrap;
}

.guest-notice-close {
  position: absolute;
  top: 0.25rem;
  right: 0.4rem;
  color: #b9a580;
  font-size: 0.9rem;
  line-height: 1;
}

@media (max-width: 600px) {
  .guest-notice {
    left: 0.7rem;
    right: 0.7rem;
    bottom: 5.1rem;
    max-width: none;
  }
}
</style>
