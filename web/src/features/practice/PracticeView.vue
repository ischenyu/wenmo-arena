<script setup lang="ts">
import PlayerAvatar from '@/components/user/PlayerAvatar.vue'
import BaseSelect from '@/components/common/BaseSelect.vue'
import SubjectChooser from '@/components/game/SubjectChooser.vue'
import QuestionFigure from '@/components/game/QuestionFigure.vue'
import { usePractice } from './composables/usePractice'

const {
  router,
  auth,
  subjects,
  phase,
  loading,
  starting,
  questions,
  index,
  selected,
  answerText,
  result,
  score,
  correctCount,
  inputEl,
  config,
  roundOptions,
  durationOptions,
  timerLabel,
  answeredCount,
  difficultyOptions,
  workOptions,
  qtypeOptions,
  question,
  progress,
  accuracy,
  isCorrect,
  toggleDifficulty,
  startPractice,
  submitAnswer,
  nextQuestion,
  restart,
} = usePractice()
</script>

<template>
  <div class="page practice-page">
    <div class="container">
      <header class="practice-head">
        <div>
          <span class="eyebrow">单人练习</span>
          <h1>自己练一练，<span>答案马上见分晓</span></h1>
          <p>不用等朋友，也不影响排行榜。选好范围就开始。</p>
        </div>
        <div class="practice-user">
          <PlayerAvatar
            :id="auth.user?.id"
            :nickname="auth.user?.nickname"
            :size="38"
            :ring="false"
          />
          <span>{{ auth.user?.nickname }}</span>
        </div>
      </header>

      <section v-if="phase === 'setup'" class="practice-setup panel">
        <div class="setup-title">
          <div class="setup-icon">练</div>
          <div>
            <h2>来一组练习</h2>
            <p>做完马上看答案和解析。</p>
          </div>
        </div>
        <div class="subject-block">
          <SubjectChooser
            v-model:subject="config.subject"
            v-model:max-level="config.maxLevel"
            :subjects="subjects"
          />
        </div>
        <div class="setup-grid">
          <div class="field">
            <label>模式</label>
            <div class="segmented large">
              <button
                type="button"
                :class="{ active: config.mode === 'standard' }"
                @click="config.mode = 'standard'"
              >
                标准
              </button>
              <button
                type="button"
                :class="{ active: config.mode === 'extreme' }"
                @click="config.mode = 'extreme'"
              >
                极限
              </button>
            </div>
          </div>
          <div v-if="config.mode === 'standard'" class="field">
            <label>题目数量</label>
            <div class="segmented large">
              <button
                v-for="n in roundOptions"
                :key="n"
                type="button"
                :class="{ active: config.rounds === n }"
                @click="config.rounds = n"
              >
                {{ n }} 题
              </button>
            </div>
          </div>
          <div v-else class="field">
            <label>持续时间/分钟</label>
            <div class="segmented large">
              <button
                v-for="n in durationOptions"
                :key="n"
                type="button"
                :class="{ active: config.durationMinutes === n }"
                @click="config.durationMinutes = n"
              >
                {{ n }}
              </button>
            </div>
          </div>
          <div class="field">
            <label>篇目范围</label>
            <BaseSelect
              v-model="config.workId"
              :options="workOptions"
              placeholder="全部题库"
              aria-label="选择篇目范围"
            />
          </div>
          <div class="field">
            <label>题型</label>
            <BaseSelect
              v-model="config.qtype"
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
                :class="{ active: config.difficulty.includes(item.value) }"
                @click="toggleDifficulty(item.value)"
              >
                {{ item.label }}
              </button>
            </div>
          </div>
        </div>
        <div class="setup-foot">
          <p>练习成绩只在本页展示，不会计入排行榜。</p>
          <button type="button" class="btn btn-lg" :disabled="starting" @click="startPractice">
            <span v-if="starting" class="spinner" />
            {{ starting ? '正在出题…' : '开始练习' }}
          </button>
        </div>
      </section>

      <div v-else-if="phase === 'playing' && question" class="practice-stage">
        <section class="practice-main">
          <div class="practice-progress">
            <button type="button" class="back-text" @click="restart">← 重新设置</button>
            <div class="progress-line"><i :style="{ width: `${progress}%` }" /></div>
            <span v-if="config.mode === 'extreme'">极限挑战 · {{ timerLabel }}</span>
            <span v-else>第 {{ index + 1 }} / {{ questions.length }} 题</span>
            <span class="practice-score">{{ score }} 分</span>
          </div>

          <article class="practice-card panel">
            <div class="p-meta">
              <span class="p-type">{{ question.qtype }}</span>
              <span class="p-work">{{ question.workTitle }}</span>
              <span class="p-diff">
                <i v-for="n in 3" :key="n" :class="{ lit: n <= question.difficulty }" />
              </span>
              <span class="p-mode">{{ question.mode === 'input' ? '输入题' : '选择题' }}</span>
            </div>
            <h2>{{ question.question }}</h2>
            <QuestionFigure v-if="question.figure" :svg="question.figure" />

            <div v-if="!result" class="p-options">
              <template v-if="question.mode === 'choice'">
                <button
                  v-for="(option, i) in question.options"
                  :key="i"
                  type="button"
                  class="p-option"
                  :class="{ selected: selected === i }"
                  @click="selected = i"
                >
                  <span>{{ String.fromCharCode(65 + i) }}</span>
                  <QuestionFigure
                    v-if="question.optionFigures?.[i]"
                    :svg="question.optionFigures[i]"
                    :alt="`选项 ${String.fromCharCode(65 + i)}`"
                    compact
                  />
                  <b v-if="!question.hideChoiceText || !question.optionFigures?.[i]">{{ option }}</b>
                </button>
              </template>
              <form v-else class="p-input" @submit.prevent="submitAnswer">
                <input
                  ref="inputEl"
                  v-model="answerText"
                  maxlength="120"
                  placeholder="写下你的答案"
                />
                <button type="submit" class="btn">提交</button>
              </form>
              <button
                v-if="question.mode === 'choice'"
                type="button"
                class="btn p-submit"
                :disabled="loading || selected === null"
                @click="submitAnswer"
              >
                {{ loading ? '正在判分…' : '提交答案' }}
              </button>
            </div>

            <div v-else class="p-result">
              <div class="p-result-head">
                <span :class="['verdict', isCorrect ? 'good' : 'bad']">{{
                  isCorrect ? '答对啦！' : '答错了'
                }}</span>
                <b v-if="isCorrect">+{{ result.points }} 分</b>
                <span class="p-next-hint">看看解析，再继续</span>
              </div>
              <div v-if="question.mode === 'choice'" class="p-options reveal">
                <div
                  v-for="(option, i) in question.options"
                  :key="i"
                  class="p-option"
                  :class="{
                    correct: i === result.correctIndex,
                    wrong: i === selected && i !== result.correctIndex,
                    dimmed: i !== result.correctIndex && i !== selected,
                  }"
                >
                  <span>{{ String.fromCharCode(65 + i) }}</span>
                  <QuestionFigure
                    v-if="question.optionFigures?.[i]"
                    :svg="question.optionFigures[i]"
                    :alt="`选项 ${String.fromCharCode(65 + i)}`"
                    compact
                  />
                  <b v-if="!question.hideChoiceText || !question.optionFigures?.[i]">{{ option }}</b>
                  <em v-if="i === result.correctIndex">正确答案</em>
                  <em v-else-if="i === selected">你的选择</em>
                </div>
              </div>
              <div v-else class="p-answer-compare">
                <div>
                  <small>参考答案</small><strong>{{ result.correctText }}</strong>
                </div>
                <div>
                  <small>你的答案</small
                  ><span :class="isCorrect ? 'good-text' : 'bad-text'">{{
                    result.selectedText
                  }}</span>
                </div>
              </div>
              <div class="p-explanation">
                <span>解析</span>
                <p>{{ result.explanation || '暂无解析，结合课本再理解一下。' }}</p>
              </div>
              <button type="button" class="btn p-next" @click="nextQuestion">
                {{ result.finished ? '看看成绩' : '下一题' }} →
              </button>
            </div>
          </article>
        </section>

        <aside class="practice-side panel">
          <span class="eyebrow">本次练习</span>
          <div class="side-score">{{ score }}<small> 分</small></div>
          <div class="side-stats">
            <div>
              <b>{{ correctCount }}</b
              ><span>答对</span>
            </div>
            <div>
              <b>{{ index + (result ? 1 : 0) }}</b
              ><span>已答</span>
            </div>
            <div>
              <b>{{ questions.length }}</b
              ><span>总题数</span>
            </div>
          </div>
          <div class="side-tip">选好答案再提交。练习不扣分，答错也能马上看解析。</div>
          <button type="button" class="btn btn-ghost side-leave" @click="router.push('/')">
            回首页
          </button>
        </aside>
      </div>

      <section v-else-if="phase === 'result'" class="practice-result panel">
        <div class="result-badge">
          {{ accuracy >= 80 ? '太强了' : accuracy >= 60 ? '不错哦' : '再练练' }}
        </div>
        <h2>{{ config.mode === 'extreme' ? '极限挑战结束啦' : '这组练习完成啦' }}</h2>
        <p v-if="config.mode === 'extreme'">
          时限 {{ config.durationMinutes }} 分钟，共答 {{ answeredCount }} 题，答对 {{ correctCount }} 题。
        </p>
        <p v-else>共 {{ questions.length }} 题，答对 {{ correctCount }} 题，正确率 {{ accuracy }}%。</p>
        <div class="result-score">{{ score }} <small>分</small></div>
        <div class="result-breakdown">
          <div>
            <b>{{ correctCount }}</b
            ><span>答对</span>
          </div>
          <div>
            <b>{{ (config.mode === 'extreme' ? answeredCount : questions.length) - correctCount }}</b
            ><span>答错</span>
          </div>
          <div>
            <b>{{ accuracy }}%</b><span>正确率</span>
          </div>
        </div>
        <div class="result-actions">
          <button type="button" class="btn btn-ghost" @click="router.push('/')">回首页</button>
          <button type="button" class="btn" @click="restart">再来一组</button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped src="../../styles/views/PracticeView.css"></style>
