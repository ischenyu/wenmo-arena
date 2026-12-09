<script setup lang="ts">
import { ref } from 'vue'
import { useRoute } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const hidden = ref(sessionStorage.getItem('wenmo.email.reminder') === 'off')

function close() {
  hidden.value = true
  sessionStorage.setItem('wenmo.email.reminder', 'off')
}
</script>

<template>
  <aside
    v-if="
      auth.isMember &&
      (!auth.user?.email || !auth.user?.emailVerifiedAt) &&
      route.name !== 'login' &&
      !hidden
    "
    class="email-reminder panel"
  >
    <span class="email-reminder-mark">邮</span>
    <div>
      <strong>{{ auth.user?.email ? '邮箱还未验证' : '还没绑定邮箱' }}</strong>
      <p>
        {{
          auth.user?.email
            ? '请到个人中心输入验证码完成验证。'
            : '忘记密码时将无法找回，建议现在绑定。'
        }}
      </p>
    </div>
    <RouterLink to="/profile#email" class="email-reminder-link">{{
      auth.user?.email ? '去验证 →' : '去绑定 →'
    }}</RouterLink>
    <button type="button" class="email-reminder-close" aria-label="关闭提醒" @click="close">
      ×
    </button>
  </aside>
</template>

<style scoped>
.email-reminder {
  position: fixed;
  left: 50%;
  bottom: 1.1rem;
  transform: translateX(-50%);
  z-index: 90;
  display: flex;
  align-items: center;
  gap: 0.6rem;
  width: min(500px, calc(100vw - 1.4rem));
  padding: 0.65rem 2rem 0.65rem 0.7rem;
  border: 1px solid rgba(240, 183, 77, 0.35);
  background: #fffdf6;
  box-shadow: 0 14px 36px rgba(58, 70, 52, 0.14);
}

.email-reminder-mark {
  flex: none;
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border-radius: 9px;
  background: #fff2d9;
  color: #b07c24;
  font-size: 0.7rem;
  font-weight: 800;
}

.email-reminder div {
  flex: 1;
}

.email-reminder strong {
  display: block;
  color: #6f5a35;
  font-size: 0.68rem;
}

.email-reminder p {
  margin: 0.12rem 0 0;
  color: #947f5b;
  font-size: 0.6rem;
}

.email-reminder-link {
  flex: none;
  color: #0f9d79;
  font-size: 0.62rem;
  font-weight: 700;
  white-space: nowrap;
}

.email-reminder-close {
  position: absolute;
  top: 0.25rem;
  right: 0.4rem;
  color: #b9a580;
  font-size: 0.9rem;
  line-height: 1;
}

@media (max-width: 600px) {
  .email-reminder {
    bottom: 0.7rem;
  }
}
</style>
