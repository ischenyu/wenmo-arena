import { createRouter, createWebHistory } from 'vue-router'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) return savedPosition
    if (to.hash) return { el: to.hash, behaviour: 'smooth' }
    return { top: 0 }
  },
  routes: [
    {
      path: '/',
      name: 'home',
      component: () => import('@/features/home/HomeView.vue'),
    },
    {
      path: '/login',
      name: 'login',
      component: () => import('@/features/auth/LoginView.vue'),
      meta: { hideHeader: true, guestOnly: true },
    },
    {
      path: '/oauth/callback',
      name: 'oauth-callback',
      component: () => import('@/features/auth/OAuthCallbackView.vue'),
      meta: { hideHeader: true, hideMusic: true, hideGuestNotice: true },
    },
    {
      path: '/verify-email',
      name: 'verify-email',
      component: () => import('@/features/auth/VerifyEmailView.vue'),
    },
    {
      path: '/forgot-password',
      name: 'forgot-password',
      component: () => import('@/features/auth/ForgotPasswordView.vue'),
    },
    {
      path: '/reset-password',
      name: 'reset-password',
      component: () => import('@/features/auth/ForgotPasswordView.vue'),
    },
    {
      path: '/practice',
      name: 'practice',
      component: () => import('@/features/practice/PracticeView.vue'),
    },
    {
      path: '/face-to-face',
      name: 'face',
      component: () => import('@/features/face/FaceToFaceView.vue'),
      meta: { hideHeader: true, hideMusic: true, hideGuestNotice: true },
    },
    {
      path: '/room/:code',
      name: 'room',
      component: () => import('@/features/room/RoomView.vue'),
    },
    {
      path: '/library',
      name: 'library',
      component: () => import('@/features/library/LibraryView.vue'),
    },
    {
      path: '/leaderboard',
      name: 'leaderboard',
      component: () => import('@/features/leaderboard/LeaderboardView.vue'),
    },
    {
      path: '/users/:id',
      name: 'public-profile',
      component: () => import('@/features/profile/PublicProfileView.vue'),
    },
    {
      path: '/profile',
      name: 'profile',
      component: () => import('@/features/profile/ProfileView.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/admin',
      name: 'admin',
      component: () => import('@/features/admin/AdminView.vue'),
      meta: { requiresAuth: true, admin: true },
    },
    {
      path: '/admin/announcements',
      name: 'admin-announcements',
      component: () => import('@/features/admin/AdminAnnouncements.vue'),
      meta: { requiresAuth: true, admin: true },
    },
    {
      path: '/admin/logs',
      name: 'admin-logs',
      component: () => import('@/features/admin/AdminLogsView.vue'),
      meta: { requiresAuth: true, admin: true },
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('@/features/system/NotFoundView.vue'),
    },
  ],
})

export default router
