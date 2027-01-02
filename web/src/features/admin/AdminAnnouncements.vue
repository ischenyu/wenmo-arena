<script setup lang="ts">
import { useAnnouncements } from './composables/useAnnouncements'

const { announcements, securityEvents, loading, saving, editing, form, reset, edit, save, remove } =
  useAnnouncements()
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
        <div class="ann-head-actions">
          <RouterLink to="/admin/logs" class="btn btn-sm btn-ghost">错误日志</RouterLink>
          <RouterLink to="/admin" class="btn btn-sm btn-ghost">← 返回后台</RouterLink>
        </div>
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

<style scoped src="../../styles/views/AdminAnnouncements.css"></style>
