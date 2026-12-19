<script setup lang="ts">
import PlayerAvatar from '@/components/user/PlayerAvatar.vue'
import FacePlayerPanel from './components/FacePlayerPanel.vue'
import BaseSelect from '@/components/common/BaseSelect.vue'
import SubjectChooser from '@/components/game/SubjectChooser.vue'
import { useFace } from './composables/useFace'

const {
  router,
  auth,
  subjects,
  phase,
  starting,
  state,
  showRules,
  hostResult,
  guestResult,
  hostRevealQuestion,
  guestRevealQuestion,
  hostSelected,
  guestSelected,
  hostText,
  guestText,
  hostLoading,
  guestLoading,
  hostNextLoading,
  guestNextLoading,
  accountMode,
  showPassword,
  form,
  roundOptions,
  durationOptions,
  timerLabel,
  difficultyOptions,
  workOptions,
  qtypeOptions,
  host,
  guest,
  finished,
  winner,
  isDraw,
  toggleDifficulty,
  start,
  submit,
  next,
  showFinal,
  reset,
  choose,
} = useFace()
</script>

<template>
  <div class="face-page">
    <header class="face-topbar">
      <RouterLink to="/" class="face-brand">
        <span class="brand-mark">语</span>
        <span>面对面 PK</span>
      </RouterLink>
      <div v-if="phase === 'playing' && state" class="top-score">
        <span class="top-player host">{{ host?.nickname }}</span>
        <b>{{ host?.score || 0 }}</b>
        <i>:</i>
        <b>{{ guest?.score || 0 }}</b>
        <span class="top-player guest">{{ guest?.nickname }}</span>
      </div>
      <div class="top-actions">
        <span v-if="phase === 'playing' && (state?.mode === 'extreme' || form.mode === 'extreme')" class="top-timer">
          极限 {{ timerLabel }}
        </span>
        <span v-if="auth.isGuest" class="top-guest">访客模式 · 不保存</span>
        <RouterLink v-if="auth.isGuest" to="/login" class="top-login">登录</RouterLink>
        <button v-if="phase !== 'setup'" type="button" class="top-exit" @click="reset">
          结束本局
        </button>
      </div>
    </header>

    <main class="face-main">
      <section v-if="phase === 'setup'" class="setup-screen">
        <div class="setup-intro">
          <span class="setup-kicker">课堂对战</span>
          <h1>面对面 PK</h1>
          <p>一块大屏，两位玩家，左右同时答题。不用登录，坐下就能玩。</p>
        </div>

        <div v-if="auth.isMember" class="account-switch">
          <button type="button" :class="{ active: !accountMode }" @click="accountMode = false">
            访客对战
          </button>
          <button type="button" :class="{ active: accountMode }" @click="accountMode = true">
            账号对战
          </button>
          <span>{{ accountMode ? '双方账号都计入排行榜' : '无需登录，不保存战绩' }}</span>
        </div>

        <div class="setup-grid">
          <div class="player-setup host-setup">
            <span class="setup-label">玩家一</span>
            <div class="setup-player-row">
              <PlayerAvatar
                :id="auth.user?.id"
                :nickname="auth.user?.nickname"
                :avatar="auth.user?.avatar"
                :size="54"
                :ring="false"
              />
              <div>
                <strong>{{ auth.user?.nickname || '玩家一' }}</strong>
                <small>当前设备账号</small>
              </div>
            </div>
          </div>

          <div class="vs-badge">VS</div>

          <div class="player-setup guest-setup">
            <span class="setup-label">玩家二</span>
            <template v-if="!accountMode">
              <div class="setup-player-row">
                <div class="guest-avatar">二</div>
                <div class="guest-name-field">
                  <input
                    v-model="form.opponentNickname"
                    maxlength="24"
                    placeholder="玩家二的名字"
                    aria-label="玩家二名字"
                  />
                  <small>无需登录，直接加入</small>
                </div>
              </div>
            </template>
            <template v-else>
              <div class="account-fields">
                <input
                  v-model="form.opponentUsername"
                  autocomplete="off"
                  placeholder="对手用户名"
                />
                <div class="account-password">
                  <input
                    v-model="form.opponentPassword"
                    :type="showPassword ? 'text' : 'password'"
                    autocomplete="off"
                    placeholder="对手密码"
                  />
                  <button type="button" @click="showPassword = !showPassword">
                    {{ showPassword ? '隐藏' : '显示' }}
                  </button>
                </div>
              </div>
            </template>
          </div>
        </div>

        <div class="subject-block">
          <SubjectChooser
            v-model:subject="form.subject"
            v-model:max-level="form.maxLevel"
            :subjects="subjects"
          />
        </div>

        <div class="setup-options">
          <div class="field">
            <label>模式</label>
            <div class="segmented">
              <button
                type="button"
                :class="{ active: form.mode === 'standard' }"
                @click="form.mode = 'standard'"
              >
                标准
              </button>
              <button
                type="button"
                :class="{ active: form.mode === 'extreme' }"
                @click="form.mode = 'extreme'"
              >
                极限
              </button>
            </div>
          </div>
          <div v-if="form.mode === 'standard'" class="field">
            <label>每人题数</label>
            <div class="segmented">
              <button
                v-for="n in roundOptions"
                :key="n"
                type="button"
                :class="{ active: form.rounds === n }"
                @click="form.rounds = n"
              >
                {{ n }}
              </button>
            </div>
          </div>
          <div v-else class="field">
            <label>持续时间</label>
            <div class="segmented">
              <button
                v-for="n in durationOptions"
                :key="n"
                type="button"
                :class="{ active: form.durationMinutes === n }"
                @click="form.durationMinutes = n"
              >
                {{ n }} 分
              </button>
            </div>
          </div>
          <div class="field">
            <label>篇目</label>
            <BaseSelect
              v-model="form.workId"
              :options="workOptions"
              placeholder="全部题库"
              aria-label="选择篇目"
            />
          </div>
          <div class="field">
            <label>题型</label>
            <BaseSelect
              v-model="form.qtype"
              :options="qtypeOptions"
              placeholder="不限题型"
              aria-label="选择题型"
            />
          </div>
          <div class="field">
            <label>难度</label>
            <div class="choice-chips">
              <button
                v-for="item in difficultyOptions"
                :key="item.value"
                type="button"
                :class="{ active: form.difficulty.includes(item.value) }"
                @click="toggleDifficulty(item.value)"
              >
                {{ item.label }}
              </button>
            </div>
          </div>
        </div>

        <button type="button" class="start-duel" :disabled="starting" @click="start">
          <span v-if="starting" class="spinner" />
          {{ starting ? '正在发牌…' : '开始 PK' }}
          <i>→</i>
        </button>

        <button type="button" class="rules-toggle" @click="showRules = !showRules">
          {{ showRules ? '收起规则' : '怎么玩？' }}
        </button>
        <div v-if="showRules" class="rules-card">
          两位玩家各自拿到一组题目，在同一块屏幕上同时作答。答对得分，答错不扣分，全部答完后按总分决出胜负。
          面对面模式不计入排行榜。
        </div>
      </section>

      <section v-else-if="phase === 'playing' && state" class="duel-screen">
        <div class="duel-grid">
          <FacePlayerPanel
            side="host"
            :player="host"
            :result="hostResult"
            :reveal-question="hostRevealQuestion"
            :selected="hostSelected"
            :text="hostText"
            :loading="hostLoading"
            :next-loading="hostNextLoading"
            :finished="finished"
            @choose="(i) => choose('host', i)"
            @submit="submit('host')"
            @next="next('host')"
            @show-final="showFinal"
            @update:text="hostText = $event"
          />
          <FacePlayerPanel
            side="guest"
            :player="guest"
            :result="guestResult"
            :reveal-question="guestRevealQuestion"
            :selected="guestSelected"
            :text="guestText"
            :loading="guestLoading"
            :next-loading="guestNextLoading"
            :finished="finished"
            @choose="(i) => choose('guest', i)"
            @submit="submit('guest')"
            @next="next('guest')"
            @show-final="showFinal"
            @update:text="guestText = $event"
          />
        </div>

        <div v-if="finished" class="finish-bar">
          <span>双方都答完啦</span>
          <button type="button" @click="showFinal">查看最终结果 →</button>
        </div>
      </section>

      <section v-else-if="phase === 'result' && state" class="result-screen">
        <span class="result-kicker">本局结果</span>
        <h1>{{ isDraw ? '势均力敌，平局！' : `${winner?.nickname} 赢啦！` }}</h1>
        <p v-if="state.mode === 'extreme'">
          极限 {{ state.durationSeconds ? Math.round(state.durationSeconds / 60) : '' }} 分钟 ·
          共答 {{ state.total }} 题
        </p>
        <p v-else>本局 {{ state.total }} 题 · 左右同时答题</p>
        <div class="result-duel">
          <div v-for="p in state.standings" :key="p.userId" :class="{ winner: p.rank === 1 }">
            <PlayerAvatar
              :id="p.userId"
              :nickname="p.nickname"
              :avatar="p.avatar"
              :size="64"
              :ring="false"
            />
            <span class="result-role">{{ p.role === 'host' ? '玩家一' : '玩家二' }}</span>
            <RouterLink v-if="!p.isGuest" :to="`/users/${p.userId}`" class="result-name">{{
              p.nickname
            }}</RouterLink>
            <strong v-else>{{ p.nickname }}</strong>
            <b>{{ p.score }}<small> 分</small></b>
            <em>答对 {{ p.correctCount }} 题</em>
            <i v-if="p.rank === 1">胜</i>
          </div>
        </div>
        <div class="result-actions">
          <button type="button" class="btn btn-ghost" @click="router.push('/')">回首页</button>
          <button type="button" class="btn" @click="reset">再来一局</button>
        </div>
      </section>
    </main>
  </div>
</template>

<style scoped src="../../styles/views/FaceToFaceView.css"></style>
