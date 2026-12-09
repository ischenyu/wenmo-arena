<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { api } from '@/lib/api'
import { useUIStore } from '@/stores/ui'
import type { Announcement, SecurityEvent } from '@/types'

const ui = useUIStore()
const announcements = ref<Announcement[]>([])
const securityEvents = ref<SecurityEvent[]>([])
const loading = ref(false)
const saving = ref(false)
const editing = ref<number | null>(null)
const form = reactive({ title: '', content: '', active: true, pinned: false })

async function load() {
  loading.value = true
  try {
    const [a, e] = await Promise.all([api.adminAnnouncements(), api.securityEvents()])
    announcements.value = a.items
    securityEvents.value = e.items
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '公告加载失败')
  } finally {
    loading.value = false
  }
}

function reset() {
  editing.value = null
  form.title = ''
  form.content = ''
  form.active = true
  form.pinned = false
}

function edit(item: Announcement) {
  editing.value = item.id
  form.title = item.title
  form.content = item.content
  form.active = item.active
  form.pinned = item.pinned
}

async function save() {
  if (!form.title.trim() || !form.content.trim()) {
    ui.warning('请填写公告标题和内容')
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await api.updateAnnouncement(editing.value, form)
      ui.success('公告已更新')
    } else {
      await api.createAnnouncement(form)
      ui.success('公告已发布')
    }
    reset()
    await load()
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '公告保存失败')
  } finally {
    saving.value = false
  }
}

async function remove(item: Announcement) {
  if (!window.confirm(`删除公告「${item.title}」？`)) return
  try {
    await api.deleteAnnouncement(item.id)
    ui.success('公告已删除')
    await load()
  } catch (error) {
    ui.error(error instanceof Error ? error.message : '删除失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="page admin-page">
    <div class="container">
      <header class="ann-page-head">
        <div>
          <span class="eyebrow">后台</span>
          <h1>公告与安全</h1>
          <p>发布大厅公告，查看自动封禁与异常事件。</p>
        </div>
        <RouterLink to="/admin" class="btn btn-sm btn-ghost">← 返回后台</RouterLink>
      </header>

      <section class="ann-editor panel">
        <div class="ann-editor-head">
          <div>
            <h3>{{ editing ? '编辑公告' : '发布公告' }}</h3>
            <p>公告会显示在大厅顶部，访客和登录用户都能看到。</p>
          </div>
          <button v-if="editing" type="button" class="btn btn-sm btn-ghost" @click="reset">
            取消编辑
          </button>
        </div>
        <div class="ann-form">
          <input v-model="form.title" maxlength="80" placeholder="公告标题" />
          <textarea v-model="form.content" maxlength="2000" rows="3" placeholder="公告内容…" />
          <div class="ann-form-foot">
            <label><input v-model="form.active" type="checkbox" /> 立即生效</label>
            <label><input v-model="form.pinned" type="checkbox" /> 置顶</label>
            <button type="button" class="btn btn-sm" :disabled="saving" @click="save">
              {{ saving ? '保存中…' : editing ? '保存修改' : '发布公告' }}
            </button>
          </div>
        </div>
      </section>

      <div class="data-table panel">
        <div class="data-head ann-cols">
          <span>公告</span><span>状态</span><span>时间</span><span>操作</span>
        </div>
        <div v-if="loading" class="table-loading"><span class="spinner" /> 读取中…</div>
        <div v-for="item in announcements" :key="item.id" class="data-row ann-cols">
          <div class="ann-cell">
            <strong>{{ item.title }} <em v-if="item.pinned">置顶</em></strong>
            <small>{{ item.content }}</small>
          </div>
          <span class="status-dot" :class="item.active ? 'published' : 'draft'">{{
            item.active ? '显示中' : '已下线'
          }}</span>
          <span class="muted">{{ new Date(item.createdAt).toLocaleDateString('zh-CN') }}</span>
          <div class="row-actions">
            <button type="button" @click="edit(item)">编辑</button>
            <button type="button" class="danger" @click="remove(item)">删除</button>
          </div>
        </div>
        <div v-if="!loading && !announcements.length" class="table-empty">还没有公告</div>
      </div>

      <section class="security-panel panel">
        <div class="security-head">
          <h3>安全事件</h3>
          <span>最近 50 条 · 自动封禁记录</span>
        </div>
        <div v-if="securityEvents.length" class="security-list">
          <div v-for="event in securityEvents" :key="event.id" class="security-row">
            <span class="security-kind">{{ event.kind }}</span>
            <p>{{ event.detail }}</p>
            <small>{{ new Date(event.createdAt).toLocaleString('zh-CN') }}</small>
          </div>
        </div>
        <p v-else class="muted security-empty">暂无异常记录</p>
      </section>
    </div>
  </div>
</template>

<style scoped>
.ann-page-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1rem;
  padding: 1rem 0 1.2rem;
}

.ann-page-head h1 {
  margin: 0.3rem 0 0.3rem;
  font-size: 2rem;
}

.ann-page-head p {
  margin: 0;
  color: var(--muted);
  font-size: 0.7rem;
}

.data-table {
  overflow: hidden;
}

.data-head,
.data-row {
  display: grid;
  align-items: center;
  gap: 0.75rem;
  padding: 0.7rem 0.9rem;
}

.data-head {
  color: var(--muted);
  font-size: 0.58rem;
  border-bottom: 1px solid var(--border);
}

.data-row {
  border-bottom: 1px solid rgba(26, 67, 47, 0.06);
  font-size: 0.68rem;
}

.data-row:last-child {
  border-bottom: 0;
}

.row-actions {
  display: flex;
  gap: 0.35rem;
}

.row-actions button {
  padding: 0.25rem 0.45rem;
  border-radius: 5px;
  background: #f0f8f4;
  color: #0f9d79;
  font-size: 0.55rem;
}

.row-actions button.danger {
  background: #fff0ec;
  color: #c84a31;
}

.status-dot {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  font-size: 0.58rem;
}

.status-dot::before {
  content: '';
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #20bd95;
}

.status-dot.draft::before {
  background: #b3c0b7;
}

.muted {
  color: var(--muted);
}

.table-empty,
.table-loading {
  padding: 1.2rem;
  text-align: center;
  color: var(--muted);
  font-size: 0.64rem;
}

.ann-editor {
  padding: 1rem;
  margin-bottom: 0.8rem;
}

.ann-editor-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 0.7rem;
}

.ann-editor-head h3,
.security-head h3 {
  margin: 0;
  font-size: 0.95rem;
}

.ann-editor-head p,
.security-head span {
  margin: 0.2rem 0 0;
  color: var(--muted);
  font-size: 0.62rem;
}

.ann-form {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.ann-form input,
.ann-form textarea {
  width: 100%;
  padding: 0.6rem 0.7rem;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: #fbfdfb;
  font-size: 0.72rem;
  resize: vertical;
}

.ann-form-foot {
  display: flex;
  align-items: center;
  gap: 1rem;
  color: var(--muted);
  font-size: 0.62rem;
}

.ann-form-foot label {
  display: flex;
  align-items: center;
  gap: 0.25rem;
}

.ann-form-foot .btn {
  margin-left: auto;
}

.ann-cols {
  grid-template-columns: 2.2fr 0.7fr 0.7fr 0.8fr !important;
}

.ann-cell {
  display: flex;
  flex-direction: column;
  gap: 0.15rem;
  min-width: 0;
}

.ann-cell strong {
  font-size: 0.72rem;
}

.ann-cell strong em {
  font-style: normal;
  padding: 0.1rem 0.3rem;
  border-radius: 4px;
  background: #fff2d9;
  color: #b07c24;
  font-size: 0.5rem;
}

.ann-cell small {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--muted);
  font-size: 0.58rem;
}

.security-panel {
  margin-top: 0.8rem;
  padding: 1rem;
}

.security-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 1rem;
}

.security-list {
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
  margin-top: 0.6rem;
}

.security-row {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.45rem 0.55rem;
  border-radius: 7px;
  background: #fff8f4;
}

.security-kind {
  flex: none;
  padding: 0.15rem 0.35rem;
  border-radius: 4px;
  background: #ffe8dd;
  color: #b45a34;
  font-size: 0.52rem;
  font-weight: 700;
}

.security-row p {
  flex: 1;
  margin: 0;
  color: #6b594c;
  font-size: 0.6rem;
}

.security-row small {
  color: var(--muted);
  font-size: 0.54rem;
}

.security-empty {
  font-size: 0.62rem;
}
</style>
