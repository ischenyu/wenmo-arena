<script setup lang="ts">
import PlayerAvatar from '@/components/user/PlayerAvatar.vue'
import BaseModal from '@/components/common/BaseModal.vue'
import MatchHistoryList from './components/MatchHistoryList.vue'
import AchievementsPanel from './components/AchievementsPanel.vue'
import { useProfile } from './composables/useProfile'

const {
  auth,
  socket,
  history,
  loadingHistory,
  editOpen,
  saving,
  form,
  emailForm,
  bindingEmail,
  emailVerifying,
  emailResending,
  emailSent,
  uploadingAvatar,
  uploadingBackground,
  backgroundUrl,
  winRate,
  totalCorrect,
  bestScore,
  bestRank,
  achievements,
  openEdit,
  saveProfile,
  bindEmail,
  verifyEmailCode,
  resendEmailCode,
  onAvatarFile,
  onBackgroundFile,
  removeBackground,
  logout,
  sfx,
  sfxEnabled,
  musicEnabled,
  musicPlaying,
  toggleMusic,
} = useProfile()
</script>

<template>
  <div class="page profile-page">
    <div class="container">
      <header class="profile-head">
        <div
          class="profile-main panel"
          :class="{ 'has-background': backgroundUrl }"
          :style="
            backgroundUrl
              ? {
                  backgroundImage: `linear-gradient(90deg, rgba(255,255,255,.94), rgba(255,255,255,.72)), url(${backgroundUrl})`,
                  backgroundSize: 'cover',
                  backgroundPosition: 'center',
                }
              : undefined
          "
        >
          <div class="profile-bg-mark">文</div>
          <div class="avatar-area">
            <PlayerAvatar
              :id="auth.user?.id"
              :nickname="auth.user?.nickname"
              :avatar="auth.user?.avatar"
              :size="94"
              :ring="false"
            />
            <button type="button" class="edit-avatar" title="编辑个人资料" @click="openEdit">
              改
            </button>
          </div>
          <div class="profile-info">
            <div class="name-line">
              <h1>{{ auth.user?.nickname }}</h1>
              <span v-if="auth.isAdmin" class="chip chip-gold">后台管理</span>
              <span v-else-if="auth.isGuest" class="chip guest-chip">访客</span>
              <span v-else class="chip">玩家</span>
            </div>
            <span class="username">@{{ auth.user?.username }}</span>
            <span v-if="auth.user?.ipLocation" class="ip-location"
              >IP属地：{{ auth.user.ipLocation }}</span
            >
            <p>
              加入于
              {{
                auth.user?.createdAt
                  ? new Date(auth.user.createdAt).toLocaleDateString('zh-CN')
                  : '今日'
              }}
              · 一起答题，一起进步。
            </p>
            <div class="profile-actions">
              <button type="button" class="btn btn-sm btn-ghost" @click="openEdit">编辑昵称</button>
              <label v-if="auth.isMember" class="btn btn-sm btn-ghost upload-bg">
                {{ uploadingBackground ? '上传中…' : '上传主页背景' }}
                <input
                  type="file"
                  accept="image/jpeg,image/png,image/webp,image/gif"
                  hidden
                  @change="onBackgroundFile"
                />
              </label>
              <button
                v-if="auth.isMember && backgroundUrl"
                type="button"
                class="btn btn-sm btn-ghost"
                :disabled="uploadingBackground"
                @click="removeBackground"
              >
                移除背景
              </button>
              <RouterLink
                v-if="auth.isMember && auth.user?.id"
                :to="`/users/${auth.user.id}`"
                class="btn btn-sm btn-ghost"
              >
                公开主页
              </RouterLink>
              <RouterLink v-if="auth.isGuest" to="/login" class="btn btn-sm"
                >登录保存战绩</RouterLink
              >
              <RouterLink v-else to="/" class="btn btn-sm">再来一局</RouterLink>
            </div>
          </div>
          <div class="profile-stats">
            <div>
              <b>{{ auth.user?.totalScore || 0 }}</b>
              <span>总积分</span>
            </div>
            <div>
              <b>{{ auth.user?.gamesPlayed || 0 }}</b>
              <span>对局</span>
            </div>
            <div>
              <b>{{ auth.user?.wins || 0 }}</b>
              <span>胜局</span>
            </div>
            <div>
              <b>{{ winRate }}<small>%</small></b>
              <span>胜率</span>
            </div>
          </div>
        </div>
      </header>

      <div v-if="auth.isMember" id="email" class="email-panel panel">
        <div class="email-info">
          <span class="eyebrow">账号安全</span>
          <h3>
            {{
              auth.user?.emailVerifiedAt
                ? '邮箱已验证'
                : auth.user?.email
                  ? '邮箱待验证'
                  : '绑定邮箱，方便找回密码'
            }}
          </h3>
          <p v-if="auth.user?.email">
            当前邮箱：{{ auth.user.email }}
            <span v-if="auth.user.emailVerifiedAt" class="verified-badge">已验证</span>
            <span v-else class="pending-badge">待验证</span>
          </p>
          <p v-else>绑定后会向邮箱发送验证码和验证链接，验证通过后才能用于找回密码。</p>
        </div>
        <div class="email-form-wrap">
          <div class="email-form">
            <input
              v-model="emailForm.email"
              type="email"
              maxlength="254"
              placeholder="you@example.com"
            />
            <input
              v-model="emailForm.password"
              type="password"
              maxlength="72"
              placeholder="当前密码"
              autocomplete="current-password"
            />
            <button type="button" class="btn btn-sm" :disabled="bindingEmail" @click="bindEmail">
              {{ bindingEmail ? '发送中…' : auth.user?.email ? '更新并验证' : '绑定邮箱' }}
            </button>
          </div>
          <div v-if="auth.user?.email && !auth.user?.emailVerifiedAt" class="email-verify-row">
            <input
              v-model="emailForm.code"
              maxlength="6"
              inputmode="numeric"
              placeholder="6 位验证码"
            />
            <button
              type="button"
              class="btn btn-sm"
              :disabled="emailVerifying"
              @click="verifyEmailCode"
            >
              {{ emailVerifying ? '验证中…' : '验证邮箱' }}
            </button>
            <button
              type="button"
              class="email-resend"
              :disabled="emailResending"
              @click="resendEmailCode"
            >
              {{ emailResending ? '发送中…' : '重新发送' }}
            </button>
          </div>
          <p v-if="emailSent" class="email-sent-hint">
            验证码已发送，请检查收件箱和垃圾邮件；也可以在邮件中直接点击验证链接。
          </p>
        </div>
      </div>

      <div v-if="auth.isGuest" class="guest-profile-bar">
        <span class="guest-profile-mark">访</span>
        <p>当前是访客模式，昵称和战绩不会长期保存。登录后即可累积积分、保存对战记录。</p>
        <RouterLink to="/login">去登录 →</RouterLink>
      </div>

      <div class="profile-grid">
        <section class="history-panel panel">
          <div class="section-head">
            <div>
              <span class="eyebrow">最近战绩</span>
              <h2>对战记录</h2>
              <p>最近 30 场对局战绩。</p>
            </div>
            <div class="quick-stats">
              <span
                >最高单局 <b>{{ bestScore }}</b></span
              >
              <span
                >最佳名次 <b>{{ bestRank ? `#${bestRank}` : '—' }}</b></span
              >
            </div>
          </div>

          <MatchHistoryList
            :items="history"
            :loading="loadingHistory"
            empty-title="尚无对局记录"
            empty-text="开一局，记录你的第一次答题。"
            empty-to="/"
            empty-action="去答题"
          />
        </section>

        <aside class="profile-side">
          <AchievementsPanel :items="achievements" />

          <div class="settings-card panel-flat">
            <div class="side-title"><span>偏好</span></div>
            <button type="button" class="setting-line" @click="toggleMusic()">
              <span>背景乐</span>
              <b :class="{ on: musicEnabled }">{{
                musicEnabled ? (musicPlaying ? '流淌中' : '已开启') : '已关闭'
              }}</b>
            </button>
            <button type="button" class="setting-line" @click="sfx.toggle()">
              <span>游戏音效</span>
              <b :class="{ on: sfxEnabled }">{{ sfxEnabled ? '已开启' : '已关闭' }}</b>
            </button>
            <div class="setting-line static">
              <span>实时连接</span>
              <b :class="{ on: socket.isOpen }">{{
                socket.isOpen ? `在线 ${socket.latency}ms` : '连接中'
              }}</b>
            </div>
            <div class="setting-line static">
              <span>累计答对</span>
              <b>{{ totalCorrect }} 题</b>
            </div>
          </div>

          <div class="account-card panel-flat">
            <div class="side-title"><span>账号</span></div>
            <RouterLink v-if="auth.isAdmin" to="/admin" class="account-link"
              >进入后台管理 <span>→</span></RouterLink
            >
            <button type="button" class="account-link danger" @click="logout">
              退出登录 <span>⏻</span>
            </button>
          </div>

          <blockquote class="profile-quote">每天进步一点点，答题越来越顺手。</blockquote>
        </aside>
      </div>
    </div>

    <BaseModal :open="editOpen" title="修改昵称" width="460px" @close="editOpen = false">
      <div class="edit-form">
        <div class="field">
          <label for="nickname">昵称</label>
          <input id="nickname" v-model="form.nickname" maxlength="24" placeholder="2-24 个字符" />
        </div>
        <div class="field">
          <label>上传头像</label>
          <label class="avatar-upload">
            <input
              type="file"
              accept="image/jpeg,image/png,image/gif,image/webp"
              :disabled="uploadingAvatar"
              @change="onAvatarFile"
            />
            <span>{{
              uploadingAvatar ? '上传中…' : '选择图片（JPG / PNG / GIF / WebP，2MB 内）'
            }}</span>
          </label>
        </div>
        <div class="preview">
          <PlayerAvatar
            :id="auth.user?.id"
            :nickname="form.nickname"
            :avatar="auth.user?.avatar"
            :size="48"
            :ring="false"
          />
          <span>预览</span>
        </div>
      </div>
      <template #footer>
        <button type="button" class="btn btn-ghost" @click="editOpen = false">取消</button>
        <button type="button" class="btn" :disabled="saving" @click="saveProfile">保存</button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped src="../../styles/views/ProfileView.css"></style>
