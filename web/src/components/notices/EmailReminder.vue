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

<style scoped src="../../styles/components/EmailReminder.css"></style>
