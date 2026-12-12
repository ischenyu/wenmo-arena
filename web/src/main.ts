import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import { useAuthStore } from '@/stores/auth'
import './styles/base.css'
import './styles/animations.css'
import './styles/fresh.css'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(router)

router.beforeEach(async (to) => {
  const auth = useAuthStore(pinia)
  await auth.init()

  if (to.meta.requiresAuth && !auth.isLoggedIn) {
    return { name: 'home' }
  }
  if ((to.meta.guestOnly && auth.isMember) || (to.meta.admin && !auth.isAdmin)) {
    return { name: 'home' }
  }
  return true
})

router.afterEach((to) => {
  const titles: Record<string, string> = {
    home: '游戏大厅',
    login: '登录',
    'forgot-password': '找回密码',
    'verify-email': '验证邮箱',
    'reset-password': '重置密码',
    room: '答题房间',
    practice: '单人练习',
    face: '面对面 PK',
    library: '题库',
    leaderboard: '排行榜',
    profile: '个人中心',
    'public-profile': '玩家主页',
    admin: '后台管理',
  }
  const name = typeof to.name === 'string' ? to.name : ''
  document.title = `${titles[name] || '语文大比拼'} · 语文大比拼`
})

app.mount('#app')
