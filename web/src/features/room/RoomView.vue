<script setup lang="ts">
import BaseModal from '@/components/common/BaseModal.vue'
import RoomSettingsForm from '@/components/game/RoomSettingsForm.vue'
import VoicePanel from '@/components/voice/VoicePanel.vue'
import PlayerAvatar from '@/components/user/PlayerAvatar.vue'
import GameResult from '@/components/game/GameResult.vue'
import QuestionFigure from '@/components/game/QuestionFigure.vue'
import { useRoom } from './composables/useRoom'

const {
  auth,
  roomStore,
  socket,
  voice,
  code,
  room,
  game,
  question,
  phase,
  isHost,
  isPlaying,
  showResult,
  settingsOpen,
  answerInput,
  inputEl,
  chatEl,
  chatText,
  selectedIndex,
  loadingRoom,
  roomError,
  copyLabel,
  works,
  qtypes,
  subjects,
  draft,
  remainingSec,
  extreme,
  extremeLabel,
  urgent,
  submitted,
  answeredCount,
  myReveal,
  correctIndex,
  sortedPlayers,
  answeredSet,
  isMyAnswerCorrect,
  revealCountdown,
  chatMessages,
  settingsSummary,
  timerStyle,
  copyRoom,
  copyLink,
  toggleReady,
  startGame,
  submitChoice,
  submitInput,
  openSettings,
  saveSettings,
  sendChat,
  leaveRoom,
  rematch,
  dismissResult,
} = useRoom()
</script>

<template>
  <div class="page room-page">
    <div class="container">
      <div v-if="!room && !loadingRoom" class="room-error panel">
        <span class="error-mark">误</span>
        <h2>未能加入</h2>
        <p>{{ roomError || '房间可能已解散，或你仍在另一场对局中。' }}</p>
        <div class="error-actions">
          <button
            v-if="!socket.isOpen"
            type="button"
            class="btn btn-sm btn-ghost"
            @click="socket.connect()"
          >
            重连
          </button>
          <RouterLink to="/" class="btn btn-sm">返回大厅</RouterLink>
        </div>
      </div>
      <div v-else-if="!room && loadingRoom" class="loading-room">
        <div class="loading-seal"><span>语</span></div>
        <p>正在进入房间…</p>
        <button
          v-if="!socket.isOpen"
          type="button"
          class="btn btn-sm btn-ghost"
          @click="socket.connect()"
        >
          重新连接
        </button>
      </div>

      <template v-else-if="room">
        <header class="room-bar">
          <div class="room-ident">
            <RouterLink to="/" class="back-link" title="返回大厅" @click.prevent="leaveRoom"
              >←</RouterLink
            >
            <div>
              <div class="room-title-line">
                <h1>{{ isPlaying ? '答题中' : '等待开始' }}</h1>
                <span class="status-pill" :class="{ playing: isPlaying }">
                  <i />{{ isPlaying ? '对局中' : '等待中' }}
                </span>
                <span v-if="extreme" class="chip chip-gold">极限 {{ extremeLabel }}</span>
              </div>
              <div class="room-subline">
                <button type="button" class="room-code-btn" @click="copyRoom">
                  <span>{{ code }}</span>
                  <small>{{ copyLabel }}</small>
                </button>
                <span class="dot-sep">·</span>
                <span>{{ room.players.length }} / {{ room.config.maxPlayers }} 人</span>
                <span class="dot-sep">·</span>
                <span>{{ settingsSummary }}</span>
              </div>
            </div>
          </div>
          <div class="room-actions">
            <button type="button" class="icon-btn" title="复制邀请链接" @click="copyLink">⧉</button>
            <button
              v-if="!isPlaying"
              type="button"
              class="btn btn-sm btn-ghost leave-btn"
              @click="leaveRoom"
            >
              离开
            </button>
            <button
              v-else
              type="button"
              class="btn btn-sm btn-ghost"
              disabled
              title="对局中不可离开"
            >
              对局中
            </button>
          </div>
        </header>

        <div v-if="!isPlaying" class="waiting-layout">
          <section class="waiting-main">
            <div class="waiting-head">
              <div>
                <span class="eyebrow">房间里</span>
                <h2>房间里的玩家</h2>
                <p>所有人准备好，房主就可以开始。</p>
              </div>
              <div class="waiting-actions">
                <button
                  v-if="isHost"
                  type="button"
                  class="btn btn-sm btn-ghost"
                  @click="openSettings"
                >
                  房间设置
                </button>
                <button
                  type="button"
                  class="btn btn-sm"
                  :class="{ 'btn-secondary': !roomStore.isReady }"
                  @click="toggleReady"
                >
                  {{ roomStore.isReady ? '取消准备' : '准备就绪' }}
                </button>
                <button
                  v-if="isHost"
                  type="button"
                  class="btn btn-sm"
                  :disabled="!roomStore.canStart"
                  @click="startGame"
                >
                  开始游戏
                </button>
              </div>
            </div>

            <div class="player-grid">
              <div
                v-for="(player, index) in room.players"
                :key="player.userId"
                class="seat-card"
                :class="{
                  self: player.userId === auth.user?.id,
                  ready: player.ready,
                  offline: !player.online,
                }"
                :style="{ '--i': index }"
              >
                <div class="seat-top">
                  <span class="seat-index">玩家 {{ String(index + 1).padStart(2, '0') }}</span>
                  <span v-if="player.host" class="chip chip-gold">房主</span>
                  <span v-else-if="player.ready" class="chip chip-jade">已准备</span>
                  <span v-else class="chip">未准备</span>
                </div>
                <div
                  class="seat-avatar"
                  :class="{ speaking: (voice.levels[player.userId] ?? 0) > 0.08 }"
                >
                  <PlayerAvatar
                    :id="player.userId"
                    :nickname="player.nickname"
                    :avatar="player.avatar"
                    :size="72"
                    :speaking="
                      (voice.levels[player.userId] ?? 0) > 0.08 ||
                      (player.userId === auth.user?.id && voice.micLevel > 0.08)
                    "
                    :online="player.online"
                  />
                </div>
                <RouterLink
                  v-if="!player.isGuest"
                  :to="`/users/${player.userId}`"
                  class="seat-name"
                >
                  <strong
                    >{{ player.nickname
                    }}<em v-if="player.userId === auth.user?.id">（我）</em></strong
                  >
                </RouterLink>
                <strong v-else
                  >{{ player.nickname
                  }}<em v-if="player.userId === auth.user?.id">（我）</em></strong
                >
                <span class="seat-user">@{{ player.username }}</span>
                <span v-if="player.ipLocation" class="seat-ip"
                  >IP属地：{{ player.ipLocation }}</span
                >
                <span class="seat-state">
                  <i :class="{ on: player.online }" />{{
                    player.online ? (player.ready ? '已准备' : '等待准备') : '暂离'
                  }}
                </span>
              </div>

              <div
                v-for="n in Math.max(0, room.config.maxPlayers - room.players.length)"
                :key="`empty-${n}`"
                class="seat-card empty-seat"
              >
                <div class="empty-seat-mark">＋</div>
                <span>空位</span>
                <small>分享房间号 {{ code }}</small>
              </div>
            </div>

            <div class="waiting-info-grid">
              <div class="info-card panel-flat">
                <span class="info-label">本局题量</span>
                <b>{{ room.config.rounds }}<small> 题</small></b>
                <span class="info-desc">随机抽题 · 服务端判分</span>
              </div>
              <div class="info-card panel-flat">
                <span class="info-label">每题时限</span>
                <b>{{ room.config.secondsPerQuestion }}<small> 秒</small></b>
                <span class="info-desc">答得越快，速度加成越高</span>
              </div>
              <div class="info-card panel-flat">
                <span class="info-label">题库范围</span>
                <b
                  >{{ room.config.workIds?.length || 0 || '全'
                  }}<small>{{ room.config.workIds?.length ? ' 篇' : ' 库' }}</small></b
                >
                <span class="info-desc">{{
                  room.config.qtypes?.length
                    ? room.config.qtypes.slice(0, 2).join(' / ')
                    : '不限题型'
                }}</span>
              </div>
              <div class="info-card panel-flat">
                <span class="info-label">难度</span>
                <b
                  >{{ room.config.difficulty?.length ? room.config.difficulty.length : '全'
                  }}<small> 档</small></b
                >
                <span class="info-desc">简单 / 中等 / 困难</span>
              </div>
            </div>

            <div class="waiting-tip">
              <span class="tip-mark">声</span>
              <p>
                语音会先尝试 P2P 直连；网络不支持的话，会自动切到服务器中继，大家照样能听见彼此。
              </p>
            </div>
          </section>

          <aside class="waiting-side">
            <VoicePanel />
            <div class="chat-panel">
              <div class="chat-head">
                <span>房间聊天</span>
                <small>{{ room.players.length }} 人在线</small>
              </div>
              <div ref="chatEl" class="chat-body">
                <div
                  v-for="(msg, index) in chatMessages"
                  :key="`${msg.time}-${index}`"
                  class="chat-msg"
                  :class="{ system: msg.system, self: msg.userId === auth.user?.id }"
                >
                  <template v-if="msg.system">
                    <span class="system-text">{{ msg.content }}</span>
                  </template>
                  <template v-else>
                    <PlayerAvatar
                      :id="msg.userId"
                      :nickname="msg.nickname"
                      :avatar="msg.avatar"
                      :size="26"
                      :ring="false"
                    />
                    <div>
                      <RouterLink
                        v-if="!msg.isGuest"
                        :to="`/users/${msg.userId}`"
                        class="chat-name"
                      >
                        {{ msg.nickname
                        }}<small v-if="msg.ipLocation"> · {{ msg.ipLocation }}</small>
                      </RouterLink>
                      <span v-else class="chat-name"
                        >{{ msg.nickname
                        }}<small v-if="msg.ipLocation"> · {{ msg.ipLocation }}</small></span
                      >
                      <p>{{ msg.content }}</p>
                    </div>
                  </template>
                </div>
                <div v-if="!chatMessages.length" class="chat-empty">和大家说点什么吧</div>
              </div>
              <form class="chat-form" @submit.prevent="sendChat">
                <input v-model="chatText" maxlength="200" placeholder="说点什么…" />
                <button type="submit" class="send-btn" title="发送">↑</button>
              </form>
            </div>
          </aside>
        </div>

        <div v-else-if="game" class="play-layout">
          <aside class="score-side">
            <div class="score-head">
              <span class="eyebrow">实时比分</span>
              <span class="round-count">{{
                extreme ? '极限挑战' : `${game.index} / ${game.total}`
              }}</span>
            </div>
            <div class="score-list">
              <div
                v-for="(player, index) in sortedPlayers"
                :key="player.userId"
                class="score-row"
                :class="{
                  self: player.userId === auth.user?.id,
                  answered: answeredSet.has(player.userId),
                }"
              >
                <span class="score-rank">{{ String(index + 1).padStart(2, '0') }}</span>
                <PlayerAvatar
                  :id="player.userId"
                  :nickname="player.nickname"
                  :avatar="player.avatar"
                  :size="38"
                  :speaking="(voice.levels[player.userId] ?? 0) > 0.08"
                  :online="player.online"
                />
                <div class="score-info">
                  <span>{{ player.nickname }}</span>
                  <small>{{ answeredSet.has(player.userId) ? '已作答' : '思考中' }}</small>
                </div>
                <b>{{ player.score }}</b>
              </div>
            </div>
            <div class="score-foot">
              <span>答题进度 {{ answeredCount }} / {{ room.players.length }}</span>
              <div class="progress-dots">
                <i
                  v-for="p in room.players"
                  :key="p.userId"
                  :class="{ on: answeredSet.has(p.userId) }"
                />
              </div>
            </div>
          </aside>

          <section class="question-stage">
            <div class="question-topbar">
              <div class="q-progress">
                <span>{{ extreme ? `极限挑战 · 第 ${game.index} 题` : `第 ${game.index} 题` }}</span>
                <div v-if="!extreme" class="q-progress-line">
                  <i :style="{ width: `${(game.index / game.total) * 100}%` }" />
                </div>
                <span class="q-total">{{ extreme ? '限时无限答题' : `共 ${game.total} 题` }}</span>
              </div>
              <div class="timer-wrap" :class="{ urgent, reveal: phase === 'reveal' }">
                <div class="timer-ring" :style="timerStyle">
                  <div class="timer-inner">
                    <b>{{ phase === 'reveal' ? revealCountdown : remainingSec }}</b>
                    <small>{{ phase === 'reveal' ? '秒后继续' : '秒' }}</small>
                  </div>
                </div>
              </div>
            </div>

            <Transition name="pop" mode="out-in">
              <article :key="game.question?.id || game.index" class="question-card panel">
                <div class="q-meta">
                  <span class="q-type">{{ question?.qtype }}</span>
                  <span class="q-work">{{ question?.workTitle }}</span>
                  <span class="q-diff">
                    <i v-for="n in 3" :key="n" :class="{ lit: n <= (question?.difficulty || 1) }" />
                  </span>
                  <span class="q-mode">{{
                    question?.mode === 'input' ? '输入作答' : '选择作答'
                  }}</span>
                </div>

                <h2 class="q-text">{{ question?.question }}</h2>
                <QuestionFigure v-if="question?.figure" :svg="question.figure" />

                <div v-if="phase === 'question'">
                  <div v-if="question?.mode === 'choice'" class="options">
                    <button
                      v-for="(option, index) in question.options"
                      :key="index"
                      type="button"
                      class="option"
                      :class="{
                        selected: selectedIndex === index,
                        submitted: submitted,
                      }"
                      :disabled="submitted"
                      @click="submitChoice(index)"
                    >
                      <span class="option-key">{{ String.fromCharCode(65 + index) }}</span>
                      <QuestionFigure
                        v-if="question.optionFigures?.[index]"
                        :svg="question.optionFigures[index]"
                        :alt="`选项 ${String.fromCharCode(65 + index)}`"
                        compact
                      />
                      <span
                        v-if="!question.hideChoiceText || !question.optionFigures?.[index]"
                        class="option-text"
                        >{{ option }}</span
                      >
                      <span v-if="selectedIndex === index && submitted" class="option-state"
                        >已提交</span
                      >
                    </button>
                  </div>

                  <form v-else class="input-answer" @submit.prevent="submitInput">
                    <div class="answer-input-wrap">
                      <span class="input-prefix">答</span>
                      <input
                        ref="inputEl"
                        v-model="answerInput"
                        :disabled="submitted"
                        placeholder="写下你的答案，支持同义表达"
                        maxlength="120"
                        autocomplete="off"
                      />
                      <button type="submit" class="btn" :disabled="submitted">提交</button>
                    </div>
                    <p class="input-hint">标点与空格不影响判分，答案由服务端校验。</p>
                  </form>

                  <div v-if="submitted" class="waiting-answer">
                    <span class="pulse-dot" />
                    已提交，等待其他玩家提交…
                    <span class="muted">{{ answeredCount }} / {{ room.players.length }}</span>
                  </div>
                </div>

                <div v-else class="reveal-block">
                  <div class="reveal-head">
                    <span class="verdict" :class="isMyAnswerCorrect ? 'good' : 'bad'">
                      {{ isMyAnswerCorrect ? '答对了' : '答错了' }}
                    </span>
                    <span v-if="myReveal" class="points">+{{ myReveal.points }} 分</span>
                    <span class="next-count">下一题 {{ revealCountdown }}s</span>
                  </div>

                  <div v-if="question?.mode === 'choice'" class="options reveal-options">
                    <div
                      v-for="(option, index) in question.options"
                      :key="index"
                      class="option"
                      :class="{
                        correct: index === correctIndex,
                        wrong: index === selectedIndex && index !== correctIndex,
                        dimmed: index !== correctIndex && index !== selectedIndex,
                      }"
                    >
                      <span class="option-key">{{ String.fromCharCode(65 + index) }}</span>
                      <QuestionFigure
                        v-if="question.optionFigures?.[index]"
                        :svg="question.optionFigures[index]"
                        :alt="`选项 ${String.fromCharCode(65 + index)}`"
                        compact
                      />
                      <span
                        v-if="!question.hideChoiceText || !question.optionFigures?.[index]"
                        class="option-text"
                        >{{ option }}</span
                      >
                      <span v-if="index === correctIndex" class="option-state">正确答案</span>
                      <span v-else-if="index === selectedIndex" class="option-state wrong-mark"
                        >你的选择</span
                      >
                    </div>
                  </div>
                  <div v-else class="input-reveal">
                    <div>
                      <small>参考答案</small>
                      <strong>{{ game.reveal?.correctText }}</strong>
                    </div>
                    <div>
                      <small>你的答案</small>
                      <span :class="isMyAnswerCorrect ? 'jade' : 'vermilion'">{{
                        myReveal?.answerText || '未作答'
                      }}</span>
                    </div>
                  </div>

                  <div class="explanation">
                    <span class="exp-label">解</span>
                    <p>{{ game.reveal?.explanation }}</p>
                  </div>

                  <div class="reveal-players">
                    <div
                      v-for="ans in game.reveal?.answers"
                      :key="ans.userId"
                      class="reveal-player"
                      :class="{ correct: ans.correct }"
                    >
                      <PlayerAvatar
                        :id="ans.userId"
                        :nickname="ans.nickname"
                        :avatar="ans.avatar"
                        :size="26"
                        :ring="false"
                      />
                      <span class="rp-name">{{ ans.nickname }}</span>
                      <span class="rp-answer">{{ ans.answerText || '未作答' }}</span>
                      <b>{{ ans.correct ? `+${ans.points}` : '+0' }}</b>
                    </div>
                  </div>
                </div>
              </article>
            </Transition>
          </section>

          <aside class="play-side">
            <VoicePanel />
            <div class="chat-panel">
              <div class="chat-head">
                <span>房间聊天</span>
                <small>{{ room.players.length }} 人</small>
              </div>
              <div ref="chatEl" class="chat-body">
                <div
                  v-for="(msg, index) in chatMessages"
                  :key="`${msg.time}-${index}`"
                  class="chat-msg"
                  :class="{ system: msg.system, self: msg.userId === auth.user?.id }"
                >
                  <template v-if="msg.system">
                    <span class="system-text">{{ msg.content }}</span>
                  </template>
                  <template v-else>
                    <PlayerAvatar
                      :id="msg.userId"
                      :nickname="msg.nickname"
                      :avatar="msg.avatar"
                      :size="26"
                      :ring="false"
                    />
                    <div>
                      <RouterLink
                        v-if="!msg.isGuest"
                        :to="`/users/${msg.userId}`"
                        class="chat-name"
                      >
                        {{ msg.nickname
                        }}<small v-if="msg.ipLocation"> · {{ msg.ipLocation }}</small>
                      </RouterLink>
                      <span v-else class="chat-name"
                        >{{ msg.nickname
                        }}<small v-if="msg.ipLocation"> · {{ msg.ipLocation }}</small></span
                      >
                      <p>{{ msg.content }}</p>
                    </div>
                  </template>
                </div>
                <div v-if="!chatMessages.length" class="chat-empty">还没人说话，来打个招呼</div>
              </div>
              <form class="chat-form" @submit.prevent="sendChat">
                <input v-model="chatText" maxlength="200" placeholder="说点什么…" />
                <button type="submit" class="send-btn">↑</button>
              </form>
            </div>
          </aside>
        </div>
      </template>
    </div>

    <BaseModal :open="settingsOpen" title="房间设置" width="620px" @close="settingsOpen = false">
      <RoomSettingsForm v-model="draft" :works="works" :qtypes="qtypes" :subjects="subjects" />
      <template #footer>
        <button type="button" class="btn btn-ghost" @click="settingsOpen = false">取消</button>
        <button type="button" class="btn" @click="saveSettings">保存设置</button>
      </template>
    </BaseModal>

    <GameResult
      v-if="roomStore.gameOver && showResult"
      :result="roomStore.gameOver"
      :room-code="code"
      @close="dismissResult"
      @leave="leaveRoom"
      @rematch="rematch"
    />
  </div>
</template>

<style scoped src="../../styles/views/RoomView.css"></style>
