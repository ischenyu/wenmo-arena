<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import type { BookSummary, RoomConfig, Subject, Work } from '@/types'
import SubjectChooser from '@/components/game/SubjectChooser.vue'
import { api } from '@/api'

const config = defineModel<RoomConfig>({ required: true })
const props = withDefaults(
  defineProps<{
    minPlayers?: number
    maxPlayers?: number
    works: Work[]
    qtypes: string[]
    subjects?: Subject[]
    books?: BookSummary[]
    disabled?: boolean
  }>(),
  { minPlayers: 2, maxPlayers: 6, subjects: () => [], books: () => [], disabled: false },
)

const workSearch = ref('')
const worksOpen = ref(false)
const subjectQtypes = ref<string[]>(props.qtypes)
const playerOptions = computed(() =>
  Array.from({ length: props.maxPlayers - props.minPlayers + 1 }, (_, i) => props.minPlayers + i),
)
const durationOptions = Array.from({ length: 10 }, (_, index) => index + 1)
const difficulties = [
  { value: 1, label: '简单' },
  { value: 2, label: '中等' },
  { value: 3, label: '困难' },
]

const scopedWorks = computed(() =>
  props.works.filter(
    (work) =>
      (!config.value.subject || work.subject === config.value.subject) &&
      (!config.value.maxLevel || (work.levelRank || 0) <= config.value.maxLevel),
  ),
)

const filteredWorks = computed(() => {
  const key = workSearch.value.trim().toLowerCase()
  if (!key) return scopedWorks.value.slice(0, 80)
  return scopedWorks.value
    .filter(
      (w) =>
        w.title.toLowerCase().includes(key) ||
        (w.book || '').toLowerCase().includes(key) ||
        (w.description || '').toLowerCase().includes(key),
    )
    .slice(0, 80)
})

const selectedWorkNames = computed(() => {
  if (!config.value.workIds.length) return '全部题库'
  const names = scopedWorks.value
    .filter((w) => config.value.workIds.includes(w.id))
    .map((w) => w.title.replace(/[《》]/g, ''))
  return names.length > 2
    ? `${names.slice(0, 2).join('、')} 等 ${names.length} 篇`
    : names.join('、')
})

function toggleNum<T>(list: T[], value: T) {
  const idx = list.indexOf(value)
  if (idx >= 0) list.splice(idx, 1)
  else list.push(value)
}

function toggleWork(id: number) {
  toggleNum(config.value.workIds, id)
}

function setAllWorks() {
  config.value.workIds = []
  worksOpen.value = false
}

async function loadQtypes() {
  try {
    const data = await api.questionTypes(config.value.subject)
    subjectQtypes.value = data.items
  } catch {
    subjectQtypes.value = props.qtypes
  }
}

function resetForSubjectChange() {
  config.value.workIds = []
  config.value.qtypes = []
  workSearch.value = ''
  worksOpen.value = false
}

function onSubjectChange(value: string) {
  config.value.subject = value
  config.value.maxLevel = 0
  resetForSubjectChange()
  void loadQtypes()
}

function onLevelChange(value: number) {
  config.value.maxLevel = value
  resetForSubjectChange()
  void loadQtypes()
}

watch(
  () => props.qtypes,
  (value) => {
    if (!subjectQtypes.value.length) subjectQtypes.value = value
  },
)

onMounted(() => void loadQtypes())
</script>

<template>
  <div class="settings-form" :class="{ disabled }">
    <div v-if="subjects.length" class="setting-block">
      <div class="setting-label">
        <span>科目与级别</span>
        <small>高级别自动包含低级别</small>
      </div>
      <SubjectChooser
        :subject="config.subject"
        :max-level="config.maxLevel"
        :subjects="subjects"
        compact
        @update:subject="onSubjectChange"
        @update:max-level="onLevelChange"
      />
    </div>

    <div class="setting-row">
      <div class="setting-label">
        <span>房间模式</span>
        <small>{{ config.mode === 'extreme' ? '限时无限答题' : '固定题量' }}</small>
      </div>
      <div class="segmented">
        <button
          type="button"
          :class="{ active: (config.mode || 'standard') === 'standard' }"
          :disabled="disabled"
          @click="config.mode = 'standard'"
        >
          标准
        </button>
        <button
          type="button"
          :class="{ active: config.mode === 'extreme' }"
          :disabled="disabled"
          @click="config.mode = 'extreme'"
        >
          极限
        </button>
      </div>
    </div>

    <div class="setting-row">
      <div class="setting-label">
        <span>房间人数</span>
        <small>最多 {{ config.maxPlayers }} 人</small>
      </div>
      <div class="segmented">
        <button
          v-for="n in playerOptions"
          :key="n"
          type="button"
          :class="{ active: config.maxPlayers === n }"
          :disabled="disabled"
          @click="config.maxPlayers = n"
        >
          {{ n }}
        </button>
      </div>
    </div>

    <div v-if="(config.mode || 'standard') === 'standard'" class="setting-row">
      <div class="setting-label">
        <span>题目数量</span>
        <small>共 {{ config.rounds }} 题</small>
      </div>
      <div class="range-wrap">
        <input
          v-model.number="config.rounds"
          type="range"
          min="3"
          max="20"
          step="1"
          :disabled="disabled"
        />
        <b>{{ config.rounds }}</b>
      </div>
    </div>
    <div v-else class="setting-row">
      <div class="setting-label">
        <span>极限时长/分钟</span>
        <small>{{ config.durationMinutes || 3 }} 分钟内无限答题</small>
      </div>
      <div class="segmented">
        <button
          v-for="n in durationOptions"
          :key="n"
          type="button"
          :class="{ active: config.durationMinutes === n }"
          :disabled="disabled"
          @click="config.durationMinutes = n"
        >
          {{ n }}
        </button>
      </div>
    </div>

    <div class="setting-row">
      <div class="setting-label">
        <span>每题时限</span>
        <small>{{ config.secondsPerQuestion }} 秒</small>
      </div>
      <div class="range-wrap">
        <input
          v-model.number="config.secondsPerQuestion"
          type="range"
          min="8"
          max="60"
          step="2"
          :disabled="disabled"
        />
        <b>{{ config.secondsPerQuestion }}s</b>
      </div>
    </div>

    <div class="setting-block">
      <div class="setting-label">
        <span>难度</span>
        <small>不选则不限</small>
      </div>
      <div class="chip-row">
        <button
          v-for="d in difficulties"
          :key="d.value"
          type="button"
          class="select-chip"
          :class="{ active: config.difficulty.includes(d.value) }"
          :disabled="disabled"
          @click="toggleNum(config.difficulty, d.value)"
        >
          {{ d.label }}
        </button>
      </div>
    </div>

    <div class="setting-block">
      <div class="setting-label">
        <span>题型</span>
        <small>不选则不限</small>
      </div>
      <div class="chip-row scroll">
        <button
          v-for="t in subjectQtypes.slice(0, 24)"
          :key="t"
          type="button"
          class="select-chip small"
          :class="{ active: config.qtypes.includes(t) }"
          :disabled="disabled"
          @click="toggleNum(config.qtypes, t)"
        >
          {{ t }}
        </button>
      </div>
    </div>

    <div class="setting-block">
      <div class="setting-label">
        <span>篇目范围</span>
        <small>{{ selectedWorkNames }}</small>
      </div>
      <button
        type="button"
        class="work-toggle"
        :disabled="disabled"
        @click="worksOpen = !worksOpen"
      >
        <span>{{ config.workIds.length ? `已选 ${config.workIds.length} 篇` : '全部篇目' }}</span>
        <b>{{ worksOpen ? '收起' : '选择' }}</b>
      </button>
      <div v-if="worksOpen" class="work-picker">
        <div class="picker-tools">
          <input v-model="workSearch" type="search" placeholder="搜索篇目 / 册次" />
          <button type="button" class="chip" @click="setAllWorks">全部</button>
        </div>
        <div class="work-options">
          <label
            v-for="w in filteredWorks"
            :key="w.id"
            class="work-option"
            :class="{ checked: config.workIds.includes(w.id) }"
          >
            <input
              type="checkbox"
              :checked="config.workIds.includes(w.id)"
              :disabled="disabled"
              @change="toggleWork(w.id)"
            />
            <span class="w-title">{{ w.title }}</span>
            <small>{{ w.book }}</small>
          </label>
          <div v-if="!filteredWorks.length" class="picker-empty">没有匹配的篇目</div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped src="../../styles/components/RoomSettingsForm.css"></style>
