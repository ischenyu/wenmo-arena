<script setup lang="ts">
import WorkCard from '@/components/game/WorkCard.vue'
import BaseModal from '@/components/common/BaseModal.vue'
import Pagination from '@/components/common/Pagination.vue'
import BaseSelect from '@/components/common/BaseSelect.vue'
import QuestionFigure from '@/components/game/QuestionFigure.vue'
import { useLibrary } from './composables/useLibrary'

const {
  works,
  books,
  qtypes,
  subjects,
  activeSubject,
  maxLevel,
  total,
  page,
  pageSize,
  search,
  activeBook,
  loading,
  detailWork,
  detailQuestions,
  detailTotal,
  detailPage,
  detailLoading,
  detailOpen,
  currentSubject,
  levelOptions,
  chooseSubject,
  chooseLevel,
  changePage,
  chooseBook,
  clearSearch,
  resetFilters,
  onSearchInput,
  openWork,
  changeDetailPage,
} = useLibrary()
</script>

<template>
  <div class="page library-page">
    <div class="container">
      <header class="library-head">
        <div class="head-copy">
          <span class="eyebrow">课本里的题</span>
          <h1>课本真题，<span>随便刷</span></h1>
          <p>从必修到选择性必修，诗词、文言、默写全都有。看看篇目和题型，答案只在实战揭晓。</p>
        </div>
        <div class="head-stats">
          <div>
            <b>{{ total }}</b
            ><span>篇作品</span>
          </div>
          <div>
            <b>{{ books.length }}</b
            ><span>个分册</span>
          </div>
          <div>
            <b>{{ qtypes.length }}</b
            ><span>种题型</span>
          </div>
        </div>
      </header>

      <div class="filter-bar panel">
        <div class="search-box">
          <span class="search-icon">⌕</span>
          <input
            v-model="search"
            type="search"
            placeholder="搜索篇目、册次或简介…"
            @input="onSearchInput"
          />
          <button v-if="search" type="button" class="clear-search" @click="clearSearch">×</button>
        </div>
        <div class="subject-chips">
          <button
            type="button"
            class="book-chip"
            :class="{ active: !activeSubject }"
            @click="chooseSubject('')"
          >
            全部学科
          </button>
          <button
            v-for="subject in subjects"
            :key="subject.code"
            type="button"
            class="book-chip"
            :class="{ active: activeSubject === subject.code }"
            @click="chooseSubject(subject.code)"
          >
            {{ subject.name }}
          </button>
          <div v-if="currentSubject?.levels.length" class="library-level">
            <BaseSelect
              :model-value="maxLevel"
              :options="levelOptions"
              size="sm"
              aria-label="选择词汇级别"
              @update:model-value="chooseLevel"
            />
          </div>
        </div>
        <div class="book-chips">
          <button
            type="button"
            class="book-chip"
            :class="{ active: !activeBook }"
            @click="chooseBook('')"
          >
            全部分册
          </button>
          <button
            v-for="book in books"
            :key="book.book"
            type="button"
            class="book-chip"
            :class="{ active: activeBook === book.book }"
            @click="chooseBook(book.book)"
          >
            {{ book.book }}
            <small>{{ book.workCount }}</small>
          </button>
        </div>
      </div>

      <div v-if="loading" class="works-grid">
        <div v-for="n in 8" :key="n" class="skeleton-card" />
      </div>
      <div v-else-if="works.length" class="works-grid">
        <WorkCard
          v-for="(work, index) in works"
          :key="work.id"
          :work="work"
          :index="index"
          @select="openWork"
        />
      </div>
      <div v-else class="empty panel">
        <span class="empty-mark">题</span>
        <div>
          <strong>未找到符合条件的篇目</strong>
          <p>换个关键词，或切换分册试试。</p>
        </div>
        <button type="button" class="btn btn-sm" @click="resetFilters">重置筛选</button>
      </div>

      <Pagination :page="page" :page-size="pageSize" :total="total" @change="changePage" />

      <div class="qtype-cloud">
        <span class="cloud-label">题型一览</span>
        <span v-for="t in qtypes.slice(0, 18)" :key="t" class="qtype-tag">{{ t }}</span>
      </div>
    </div>

    <BaseModal
      :open="detailOpen"
      :title="detailWork?.title || '篇目详情'"
      width="760px"
      @close="detailOpen = false"
    >
      <div v-if="detailWork" class="work-detail">
        <div class="detail-meta">
          <span class="chip chip-gold">{{ detailWork.book || '未分册' }}</span>
          <span v-if="detailWork.unit" class="chip">{{ detailWork.unit }}</span>
          <span class="chip">{{ detailWork.questionCount }} 题</span>
          <span class="chip">难度 {{ detailWork.difficulty }}/3</span>
        </div>
        <p class="detail-desc">{{ detailWork.description || '课本篇目，题库内容持续整理中。' }}</p>
        <div class="no-answer-note">
          <span>注</span>
          此处仅展示题干与选项，不公开答案；进入对局后由服务端统一判分。
        </div>

        <div v-if="detailLoading" class="detail-loading"><span class="spinner" /> 正在查看…</div>
        <div v-else class="question-list">
          <article v-for="(q, index) in detailQuestions" :key="q.id" class="question-item">
            <div class="qi-head">
              <span class="qi-index">{{
                String((detailPage - 1) * 8 + index + 1).padStart(2, '0')
              }}</span>
              <span class="q-type">{{ q.qtype }}</span>
              <span class="qi-mode">{{ q.mode === 'input' ? '输入题' : '选择题' }}</span>
            </div>
            <p class="qi-text">{{ q.question }}</p>
            <QuestionFigure v-if="q.figure" :svg="q.figure" />
            <div v-if="q.mode === 'choice'" class="qi-options">
              <span v-for="(opt, oi) in q.options" :key="oi">
                <b>{{ String.fromCharCode(65 + oi) }}</b>
                <QuestionFigure
                  v-if="q.optionFigures?.[oi]"
                  :svg="q.optionFigures[oi]"
                  :alt="`选项 ${String.fromCharCode(65 + oi)}`"
                  compact
                />
                <template v-if="!q.hideChoiceText || !q.optionFigures?.[oi]">{{ opt }}</template>
              </span>
            </div>
            <span v-else class="qi-input-hint">本题为输入作答，答案将在对局中校验。</span>
          </article>
          <div v-if="!detailQuestions.length" class="detail-empty">该篇目暂无公开题目。</div>
        </div>

        <div v-if="detailTotal > 8" class="detail-pager">
          <button
            type="button"
            :disabled="detailPage <= 1"
            @click="changeDetailPage(detailPage - 1)"
          >
            ← 上一页
          </button>
          <span>{{ detailPage }} / {{ Math.ceil(detailTotal / 8) }}</span>
          <button
            type="button"
            :disabled="detailPage >= Math.ceil(detailTotal / 8)"
            @click="changeDetailPage(detailPage + 1)"
          >
            下一页 →
          </button>
        </div>
      </div>
    </BaseModal>
  </div>
</template>

<style scoped src="../../styles/views/LibraryView.css"></style>
