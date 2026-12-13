<script setup lang="ts">
import PlayerAvatar from '@/components/user/PlayerAvatar.vue'
import QuestionFigure from '@/components/game/QuestionFigure.vue'
import type { FaceReveal, FaceSide, ModeQuestion } from '@/types'

const props = withDefaults(
  defineProps<{
    side: 'host' | 'guest'
    player?: FaceSide
    result?: FaceReveal | null
    revealQuestion?: ModeQuestion | null
    selected?: number | null
    text?: string
    loading?: boolean
    nextLoading?: boolean
    finished?: boolean
  }>(),
  {
    player: undefined,
    result: null,
    revealQuestion: null,
    selected: null,
    text: '',
    loading: false,
    nextLoading: false,
    finished: false,
  },
)

const emit = defineEmits<{
  choose: [index: number]
  submit: []
  next: []
  showFinal: []
  'update:text': [value: string]
}>()

function onInput(event: Event) {
  emit('update:text', (event.target as HTMLInputElement).value)
}

const label = props.side === 'host' ? '玩家一' : '玩家二'
</script>

<template>
  <section
    class="duel-side"
    :class="[`side-${props.side}`, { done: props.player?.finished && !props.result }]"
  >
    <header class="side-head">
      <div class="side-id">
        <PlayerAvatar
          :id="props.player?.userId"
          :nickname="props.player?.nickname"
          :avatar="props.player?.avatar"
          :size="44"
          :ring="false"
        />
        <div>
          <span class="side-role" :class="{ guest: props.side === 'guest' }">{{ label }}</span>
          <strong>{{ props.player?.nickname }}</strong>
        </div>
      </div>
      <div class="side-score">
        <b>{{ props.player?.score || 0 }}</b
        ><small>分</small>
      </div>
    </header>
    <div class="side-progress" :class="{ guest: props.side === 'guest' }">
      <i
        :style="{
          width: `${((props.player?.answeredCount || 0) / Math.max(1, props.player?.total || 1)) * 100}%`,
        }"
      />
    </div>

    <div v-if="props.result && !props.finished" class="side-reveal">
      <span
        class="reveal-verdict"
        :class="{ good: props.result.correct, bad: !props.result.correct }"
      >
        {{ props.result.correct ? '答对啦！' : '答错了' }}
      </span>
      <strong
        v-if="props.result.correct"
        class="reveal-points"
        :class="{ guest: props.side === 'guest' }"
      >
        +{{ props.result.points }} 分
      </strong>
      <div v-if="props.revealQuestion?.mode === 'choice'" class="reveal-options">
        <div
          v-for="(option, i) in props.revealQuestion.options"
          :key="i"
          class="reveal-option"
          :class="{
            correct: i === props.result.correctIndex,
            dimmed: i !== props.result.correctIndex,
          }"
        >
          <span>{{ String.fromCharCode(65 + i) }}</span>
          <QuestionFigure
            v-if="props.revealQuestion.optionFigures?.[i]"
            :svg="props.revealQuestion.optionFigures[i]"
            :alt="`选项 ${String.fromCharCode(65 + i)}`"
            compact
          />
          <template v-if="!props.revealQuestion.hideChoiceText || !props.revealQuestion.optionFigures?.[i]">
            {{ option }}
          </template>
        </div>
      </div>
      <div v-else class="reveal-answer">
        正确答案：<b>{{ props.result.correctText }}</b>
      </div>
      <div class="reveal-explain">
        <span>解析</span>
        <p>{{ props.result.explanation || '结合课本再理解一下。' }}</p>
      </div>
      <button
        type="button"
        class="side-next"
        :class="{ guest: props.side === 'guest' }"
        :disabled="props.nextLoading"
        @click="emit('next')"
      >
        {{
          props.nextLoading ? '加载中…' : props.player?.finished ? '已答完，等待对手' : '下一题 →'
        }}
      </button>
    </div>

    <template v-else-if="props.player?.question">
      <div class="side-question-body">
        <div class="q-meta">
          <span>{{ props.player.question.qtype }}</span>
          <span>{{ props.player.question.workTitle }}</span>
          <span class="q-mode">{{
            props.player.question.mode === 'input' ? '输入题' : '选择题'
          }}</span>
        </div>
        <h2 class="q-title">{{ props.player.question.question }}</h2>
        <QuestionFigure v-if="props.player.question.figure" :svg="props.player.question.figure" />
        <div v-if="props.player.question.mode === 'choice'" class="options">
          <button
            v-for="(option, i) in props.player.question.options"
            :key="i"
            type="button"
            class="option"
            :class="{ guest: props.side === 'guest', selected: props.selected === i }"
            @click="emit('choose', i)"
          >
            <span>{{ String.fromCharCode(65 + i) }}</span>
            <QuestionFigure
              v-if="props.player.question.optionFigures?.[i]"
              :svg="props.player.question.optionFigures[i]"
              :alt="`选项 ${String.fromCharCode(65 + i)}`"
              compact
            />
            <b v-if="!props.player.question.hideChoiceText || !props.player.question.optionFigures?.[i]">
              {{ option }}
            </b>
          </button>
        </div>
        <form
          v-else
          class="input-answer"
          :class="{ guest: props.side === 'guest' }"
          @submit.prevent="emit('submit')"
        >
          <input :value="props.text" maxlength="120" placeholder="写下答案" @input="onInput" />
          <button type="submit" :disabled="props.loading">提交</button>
        </form>
        <button
          v-if="props.player.question.mode === 'choice'"
          type="button"
          class="submit-answer"
          :class="{ guest: props.side === 'guest' }"
          :disabled="props.loading || props.selected === null"
          @click="emit('submit')"
        >
          {{ props.loading ? '判分中…' : '提交答案' }}
        </button>
      </div>
      <p class="side-hint" :class="{ guest: props.side === 'guest' }">
        {{ label }}作答区 · {{ props.side === 'guest' ? '同时答题' : '答对自动加分' }}
      </p>
    </template>

    <div v-else class="side-complete">
      <span class="complete-mark" :class="{ guest: props.side === 'guest' }">✓</span>
      <strong>{{ props.player?.nickname }} 已全部答完</strong>
      <p>
        {{
          props.finished
            ? '双方都完成了，看看结果吧'
            : props.side === 'guest'
              ? '等玩家一完成后一起结算'
              : '等玩家二完成后一起结算'
        }}
      </p>
      <button
        v-if="props.finished"
        type="button"
        class="side-next"
        :class="{ guest: props.side === 'guest' }"
        @click="emit('showFinal')"
      >
        查看结果 →
      </button>
    </div>
  </section>
</template>

<style scoped src="../../../styles/features/face/FacePlayerPanel.css"></style>
