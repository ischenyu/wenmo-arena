<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '@/lib/api'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import { useSocketStore } from '@/lib/socket'
import { sfx, sfxEnabled } from '@/lib/sfx'
import { musicEnabled, musicPlaying, toggleMusic } from '@/lib/music'
import type { MatchHistory } from '@/types'
import PlayerAvatar from '@/components/PlayerAvatar.vue'
import BaseModal from '@/components/BaseModal.vue'

const auth = useAuthStore()
const ui = useUIStore()
const socket = useSocketStore()
const router = useRouter()

const history = ref<MatchHistory[]>([])
const loadingHistory = ref(true)
const editOpen = ref(false)
const saving = ref(false)
const form = reactive({ nickname: auth.user?.nickname || '' })
const emailForm = reactive({ email: auth.user?.email || '', password: '', code: '' })
const bindingEmail = ref(false)
const emailVerifying = ref(false)
const emailResending = ref(false)
const emailSent = ref(false)
const uploadingAvatar = ref(false)

const winRate = computed(() => {
  const played = auth.user?.gamesPlayed || 0
  return played ? Math.round(((auth.user?.wins || 0) / played) * 100) : 0
})

const totalCorrect = computed(() => history.value.reduce((sum, h) => sum + h.correctCount, 0))
const bestScore = computed(() => history.value.reduce((max, h) => Math.max(max, h.score), 0))
const bestRank = computed(() => {
  if (!history.value.length) return 0
  return Math.min(...history.value.map((h) => h.rank))
})

const achievements = computed(() => [
  {
    key: 'first',
    mark: '初',
    label: '第一次答题',
    desc: '完成首场对局',
    unlocked: (auth.user?.gamesPlayed || 0) >= 1,
  },
  {
    key: 'ten',
    mark: '十',
    label: '十局达人',
    desc: '累计完成 10 局',
    unlocked: (auth.user?.gamesPlayed || 0) >= 10,
  },
  {
    key: 'win',
    mark: '魁',
    label: '拿个第一',
    desc: '获得一次第一名',
    unlocked: (auth.user?.wins || 0) >= 1,
  },
  {
    key: 'rate',
    mark: '胜',
    label: '常胜将军',
    desc: '胜率达到 60%',
    unlocked: winRate.value >= 60 && (auth.user?.gamesPlayed || 0) >= 5,
  },
])

function openEdit() {
  form.nickname = auth.user?.nickname || ''
  editOpen.value = true
}

async function saveProfile() {
  if (form.nickname.trim().length < 2) {
    ui.warning('昵称至少 2 个字符')
    return
  }
  saving.value = true
  try {
    await auth.updateProfile(form.nickname.trim())
    editOpen.value = false
    ui.success('昵称已更新')
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function bindEmail() {
  if (!emailForm.email.trim() || !emailForm.password) {
    ui.warning('请填写邮箱和当前密码')
    return
  }
  bindingEmail.value = true
  try {
    await api.bindEmail({ email: emailForm.email.trim(), password: emailForm.password })
    await auth.refresh()
    emailForm.password = ''
    emailForm.code = ''
    emailSent.value = true
    ui.success('验证码已发送到邮箱，请查收并完成验证')
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '邮箱绑定失败')
  } finally {
    bindingEmail.value = false
  }
}

async function verifyEmailCode() {
  if (emailForm.code.trim().length !== 6) {
    ui.warning('请输入 6 位验证码')
    return
  }
  emailVerifying.value = true
  try {
    await api.verifyEmail({
      email: auth.user?.email || emailForm.email.trim(),
      code: emailForm.code.trim(),
    })
    await auth.refresh()
    emailSent.value = false
    ui.success('邮箱验证成功')
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '验证码验证失败')
  } finally {
    emailVerifying.value = false
  }
}

async function resendEmailCode() {
  emailResending.value = true
  try {
    await api.resendEmailVerification()
    emailSent.value = true
    ui.success('新的验证码已发送')
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '验证码发送失败')
  } finally {
    emailResending.value = false
  }
}

async function onAvatarFile(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  uploadingAvatar.value = true
  try {
    await api.uploadAvatar(file)
    await auth.refresh()
    ui.success('头像已更新')
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '头像上传失败')
  } finally {
    uploadingAvatar.value = false
    input.value = ''
  }
}

async function logout() {
  await auth.logout()
  await router.push('/login')
}

function formatDate(value: string) {
  const date = new Date(value)
  return (
    date.toLocaleDateString('zh-CN', { month: '2-digit', day: '2-digit' }) +
    ' ' +
    date.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
  )
}

onMounted(async () => {
  try {
    await auth.refresh()
    const data = await api.history()
    history.value = data.items
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '战绩加载失败')
  } finally {
    loadingHistory.value = false
  }
})
</script>

<template>
  <div class="page profile-page">
    <div class="container">
      <header class="profile-head">
        <div class="profile-main panel">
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

          <div v-if="loadingHistory" class="history-loading">
            <span class="spinner" /> 正在检索旧局…
          </div>
          <div v-else-if="history.length" class="history-list">
            <div v-for="item in history" :key="item.id" class="history-row">
              <div class="history-date">
                <span>{{ formatDate(item.endedAt).split(' ')[0] }}</span>
                <small>{{ formatDate(item.endedAt).split(' ')[1] }}</small>
              </div>
              <div class="history-room">
                <span class="room-tag">{{ item.roomCode }}</span>
                <small>{{ item.players }} 人 · {{ item.questionCount }} 题</small>
              </div>
              <div class="history-correct">
                <span>答对 {{ item.correctCount }}</span>
                <small>/ {{ item.questionCount }}</small>
              </div>
              <div class="history-rank" :class="`rank-${Math.min(item.rank, 4)}`">
                <b>#{{ item.rank }}</b>
                <small>{{ item.rank === 1 ? '第一' : item.rank <= 3 ? '上榜' : '完赛' }}</small>
              </div>
              <div class="history-score">{{ item.score }}<small> 分</small></div>
            </div>
          </div>
          <div v-else class="empty">
            <span class="empty-mark">局</span>
            <div>
              <strong>尚无对局记录</strong>
              <p>开一局，记录你的第一次答题。</p>
            </div>
            <RouterLink to="/" class="btn btn-sm">去答题</RouterLink>
          </div>
        </section>

        <aside class="profile-side">
          <div class="achievements panel-flat">
            <div class="side-title">
              <span>成就徽章</span>
              <small
                >{{ achievements.filter((a) => a.unlocked).length }} /
                {{ achievements.length }}</small
              >
            </div>
            <div class="badge-grid">
              <div
                v-for="badge in achievements"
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

<style scoped>
.profile-head {
  padding: 1rem 0 1.5rem;
}

.profile-main {
  position: relative;
  display: flex;
  align-items: center;
  gap: 1.5rem;
  padding: 1.8rem;
  overflow: hidden;
  background:
    radial-gradient(circle at 80% 0%, rgba(18, 163, 124, 0.1), transparent 45%),
    linear-gradient(150deg, rgba(26, 38, 59, 0.72), rgba(8, 13, 22, 0.8));
  animation: rise-in 0.5s ease both;
}

.profile-bg-mark {
  position: absolute;
  right: 2rem;
  bottom: -2rem;
  font-family: var(--font-display);
  font-size: 11rem;
  line-height: 1;
  color: rgba(18, 163, 124, 0.035);
  pointer-events: none;
}

.avatar-area {
  position: relative;
  flex: none;
}

.edit-avatar {
  position: absolute;
  right: -2px;
  bottom: -2px;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: var(--ink-800);
  border: 1px solid var(--border-strong);
  color: var(--gold);
  font-size: 0.58rem;
}

.profile-info {
  flex: 1;
  min-width: 0;
}

.name-line {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  flex-wrap: wrap;
}

.name-line h1 {
  margin: 0;
  font-family: var(--font-display);
  font-size: 1.8rem;
  font-weight: 600;
  letter-spacing: 0.08em;
}

.username {
  display: block;
  margin-top: 0.15rem;
  color: var(--muted);
  font-size: 0.62rem;
}

.ip-location {
  display: inline-block;
  margin-top: 0.25rem;
  padding: 0.1rem 0.4rem;
  border: 1px solid var(--border);
  border-radius: 4px;
  color: var(--muted);
  font-size: 0.56rem;
}

.profile-info p {
  margin: 0.5rem 0 0;
  color: var(--muted);
  font-size: 0.66rem;
}

.profile-actions {
  display: flex;
  gap: 0.5rem;
  margin-top: 0.9rem;
}

.profile-stats {
  display: flex;
  gap: 2rem;
  padding-left: 2rem;
  border-left: 1px solid var(--border);
}

.profile-stats div {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
}

.profile-stats b {
  font-family: var(--font-display);
  font-size: 1.5rem;
  font-weight: 500;
  color: var(--gold-bright);
}

.profile-stats b small {
  font-size: 0.7rem;
  color: var(--gold-dim);
}

.profile-stats span {
  color: var(--muted);
  font-size: 0.56rem;
}

.email-panel {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  margin: 0.8rem 0 1rem;
  padding: 0.8rem 1rem;
}

.email-panel h3 {
  margin: 0.2rem 0;
  font-size: 0.9rem;
}

.email-panel p {
  margin: 0;
  color: var(--muted);
  font-size: 0.62rem;
}

.email-form {
  display: flex;
  align-items: center;
  gap: 0.4rem;
}

.email-form input {
  width: 170px;
  padding: 0.5rem 0.6rem;
  border: 1px solid var(--border);
  border-radius: 7px;
  background: #fbfdfb;
  font-size: 0.66rem;
}

@media (max-width: 760px) {
  .email-panel {
    align-items: flex-start;
    flex-direction: column;
  }

  .email-form {
    width: 100%;
    flex-wrap: wrap;
  }

  .email-form input {
    flex: 1;
    min-width: 140px;
  }
}

.email-info {
  min-width: 0;
}

.verified-badge,
.pending-badge {
  margin-left: 0.35rem;
  padding: 0.1rem 0.35rem;
  border-radius: 4px;
  font-size: 0.52rem;
}

.verified-badge {
  background: #eaf9f2;
  color: #0f9d79;
}

.pending-badge {
  background: #fff2d9;
  color: #b07c24;
}

.email-form-wrap {
  display: flex;
  flex-direction: column;
  gap: 0.4rem;
}

.email-verify-row {
  display: flex;
  align-items: center;
  gap: 0.35rem;
}

.email-verify-row input {
  width: 120px;
  padding: 0.5rem 0.6rem;
  border: 1px solid var(--border);
  border-radius: 7px;
  background: #fbfdfb;
  font-size: 0.66rem;
  letter-spacing: 0.15em;
}

.email-resend {
  color: var(--muted);
  font-size: 0.6rem;
}

.email-sent-hint {
  color: #8a7148 !important;
  font-size: 0.58rem !important;
}

.guest-chip {
  background: #fff5e2 !important;
  color: #a3782b !important;
}

.guest-profile-bar {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  margin: 0.8rem 0 1rem;
  padding: 0.65rem 0.85rem;
  border: 1px solid rgba(236, 183, 94, 0.3);
  border-radius: 12px;
  background: #fffdf7;
}

.guest-profile-mark {
  flex: none;
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border-radius: 8px;
  background: #fff2d9;
  color: #b07c24;
  font-size: 0.62rem;
  font-weight: 800;
}

.guest-profile-bar p {
  flex: 1;
  margin: 0;
  color: #8c7651;
  font-size: 0.64rem;
  line-height: 1.5;
}

.guest-profile-bar a {
  flex: none;
  color: #0f9d79;
  font-size: 0.62rem;
  font-weight: 700;
}

@media (max-width: 600px) {
  .guest-profile-bar {
    align-items: flex-start;
    flex-wrap: wrap;
  }
}

.profile-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 320px;
  gap: 1.1rem;
  align-items: start;
}

.history-panel {
  padding: 1.4rem;
}

.quick-stats {
  display: flex;
  gap: 1rem;
  color: var(--muted);
  font-size: 0.6rem;
}

.quick-stats b {
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.8rem;
  font-weight: 500;
}

.history-loading {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.5rem;
  padding: 3rem;
  color: var(--muted);
  font-size: 0.7rem;
}

.history-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.history-row {
  display: flex;
  align-items: center;
  gap: 1rem;
  padding: 0.7rem 0.55rem;
  border-radius: 8px;
  transition: background 0.2s;
}

.history-row:hover {
  background: rgba(255, 255, 255, 0.022);
}

.history-date {
  width: 62px;
  display: flex;
  flex-direction: column;
  color: var(--text-soft);
  font-size: 0.62rem;
}

.history-date small {
  color: var(--muted);
  font-size: 0.54rem;
}

.history-room {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 0.15rem;
}

.room-tag {
  width: fit-content;
  padding: 0.13rem 0.35rem;
  border: 1px solid var(--border);
  border-radius: 4px;
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.6rem;
  letter-spacing: 0.1em;
}

.history-room small {
  color: var(--muted);
  font-size: 0.55rem;
}

.history-correct {
  width: 90px;
  color: var(--text-soft);
  font-size: 0.64rem;
}

.history-correct small {
  color: var(--muted);
  font-size: 0.55rem;
}

.history-rank {
  width: 52px;
  display: flex;
  flex-direction: column;
  align-items: center;
}

.history-rank b {
  color: var(--muted);
  font-family: var(--font-display);
  font-size: 0.8rem;
  font-weight: 500;
}

.history-rank.rank-1 b {
  color: var(--gold-bright);
}

.history-rank.rank-2 b,
.history-rank.rank-3 b {
  color: var(--gold);
}

.history-rank small {
  color: var(--muted);
  font-size: 0.5rem;
}

.history-score {
  width: 72px;
  text-align: right;
  color: var(--gold-bright);
  font-family: var(--font-display);
  font-size: 1rem;
}

.history-score small {
  color: var(--muted);
  font-size: 0.55rem;
}

.profile-side {
  display: flex;
  flex-direction: column;
  gap: 0.8rem;
}

.achievements,
.settings-card,
.account-card {
  padding: 1rem;
}

.side-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 0.7rem;
  color: var(--text-soft);
  font-family: var(--font-display);
  font-size: 0.8rem;
  letter-spacing: 0.08em;
}

.side-title small {
  color: var(--muted);
  font-family: var(--font-body);
  font-size: 0.55rem;
}

.badge-grid {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.badge {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.45rem;
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.02);
}

.badge.locked {
  opacity: 0.38;
  filter: grayscale(0.6);
}

.badge-mark {
  flex: none;
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border-radius: 7px;
  border: 1px solid rgba(18, 163, 124, 0.22);
  background: rgba(18, 163, 124, 0.07);
  color: var(--gold);
  font-family: var(--font-display);
  font-size: 0.72rem;
}

.badge strong {
  display: block;
  color: var(--text-soft);
  font-size: 0.65rem;
  font-weight: 500;
}

.badge small {
  color: var(--muted);
  font-size: 0.52rem;
}

.setting-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 0.55rem 0.15rem;
  border-bottom: 1px solid rgba(18, 163, 124, 0.07);
  color: var(--muted);
  font-size: 0.65rem;
  text-align: left;
}

.setting-line:last-child {
  border-bottom: none;
}

.setting-line b {
  color: var(--muted);
  font-size: 0.6rem;
  font-weight: 500;
}

.setting-line b.on {
  color: var(--jade);
}

.setting-line.static {
  cursor: default;
}

.account-link {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 0.55rem 0.15rem;
  color: var(--text-soft);
  font-size: 0.66rem;
}

.account-link span {
  color: var(--muted);
}

.account-link:hover {
  color: var(--gold-bright);
}

.account-link.danger:hover {
  color: #ffb3a7;
}

.profile-quote {
  margin: 0;
  padding: 1rem;
  border: 1px dashed var(--border);
  border-radius: 10px;
  color: rgba(18, 163, 124, 0.42);
  font-family: var(--font-display);
  font-size: 0.68rem;
  line-height: 1.8;
  text-align: center;
  letter-spacing: 0.08em;
}

.avatar-upload {
  display: flex;
  align-items: center;
  padding: 0.6rem 0.7rem;
  border: 1px dashed rgba(18, 163, 124, 0.28);
  border-radius: 8px;
  background: #f4fcf7;
  color: #0f9d79;
  font-size: 0.64rem;
  cursor: pointer;
}

.avatar-upload input {
  display: none;
}

.edit-form {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.preview {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  color: var(--muted);
  font-size: 0.65rem;
}

@media (max-width: 980px) {
  .email-panel {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 1rem;
    margin: 0.8rem 0 1rem;
    padding: 0.8rem 1rem;
  }

  .email-panel h3 {
    margin: 0.2rem 0;
    font-size: 0.9rem;
  }

  .email-panel p {
    margin: 0;
    color: var(--muted);
    font-size: 0.62rem;
  }

  .email-form {
    display: flex;
    align-items: center;
    gap: 0.4rem;
  }

  .email-form input {
    width: 170px;
    padding: 0.5rem 0.6rem;
    border: 1px solid var(--border);
    border-radius: 7px;
    background: #fbfdfb;
    font-size: 0.66rem;
  }

  @media (max-width: 760px) {
    .email-panel {
      align-items: flex-start;
      flex-direction: column;
    }

    .email-form {
      width: 100%;
      flex-wrap: wrap;
    }

    .email-form input {
      flex: 1;
      min-width: 140px;
    }
  }

  .guest-chip {
    background: #fff5e2 !important;
    color: #a3782b !important;
  }

  .guest-profile-bar {
    display: flex;
    align-items: center;
    gap: 0.65rem;
    margin: 0.8rem 0 1rem;
    padding: 0.65rem 0.85rem;
    border: 1px solid rgba(236, 183, 94, 0.3);
    border-radius: 12px;
    background: #fffdf7;
  }

  .guest-profile-mark {
    flex: none;
    width: 28px;
    height: 28px;
    display: grid;
    place-items: center;
    border-radius: 8px;
    background: #fff2d9;
    color: #b07c24;
    font-size: 0.62rem;
    font-weight: 800;
  }

  .guest-profile-bar p {
    flex: 1;
    margin: 0;
    color: #8c7651;
    font-size: 0.64rem;
    line-height: 1.5;
  }

  .guest-profile-bar a {
    flex: none;
    color: #0f9d79;
    font-size: 0.62rem;
    font-weight: 700;
  }

  @media (max-width: 600px) {
    .guest-profile-bar {
      align-items: flex-start;
      flex-wrap: wrap;
    }
  }

  .profile-grid {
    grid-template-columns: 1fr;
  }

  .profile-side {
    display: grid;
    grid-template-columns: 1fr 1fr;
  }

  .profile-quote {
    grid-column: 1 / -1;
  }
}

@media (max-width: 760px) {
  .profile-main {
    flex-direction: column;
    align-items: flex-start;
  }

  .profile-stats {
    width: 100%;
    padding-left: 0;
    padding-top: 1rem;
    border-left: none;
    border-top: 1px solid var(--border);
    justify-content: space-between;
  }

  .history-row {
    gap: 0.6rem;
  }

  .history-correct {
    display: none;
  }

  .history-rank {
    width: 38px;
  }

  .history-score {
    width: 56px;
    font-size: 0.85rem;
  }
}

@media (max-width: 600px) {
  .profile-side {
    grid-template-columns: 1fr;
  }

  .quick-stats {
    display: none;
  }

  .history-date {
    display: none;
  }
}
</style>
