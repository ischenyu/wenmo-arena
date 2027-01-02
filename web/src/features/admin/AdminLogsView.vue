<script setup lang="ts">
import BaseModal from '@/components/common/BaseModal.vue'
import Pagination from '@/components/common/Pagination.vue'
import { useAdminLogs } from './composables/useAdminLogs'

const {
  items,
  total,
  last24h,
  page,
  pageSize,
  loading,
  search,
  level,
  platform,
  days,
  detail,
  detailOpen,
  detailLoading,
  load,
  onSearchInput,
  changePage,
  openDetail,
  remove,
  copyStack,
  levelLabel,
} = useAdminLogs()

function formatTime(value: string) {
  if (!value) return '—'
  return new Date(value).toLocaleString('zh-CN', { hour12: false })
}
</script>

<template>
  <div class="page admin-page">
    <div class="container">
      <header class="ann-page-head">
        <div>
          <span class="eyebrow">后台</span>
          <h1>客户端错误日志</h1>
          <p>查看 Android 客户端上报的崩溃与异常，定位闪退、兼容性与网络问题。</p>
        </div>
        <div class="log-head-actions">
          <RouterLink to="/admin" class="btn btn-sm btn-ghost">← 返回后台</RouterLink>
        </div>
      </header>

      <div class="log-summary panel">
        <div>
          <b>{{ total }}</b>
          <span>当前筛选结果</span>
        </div>
        <div>
          <b>{{ last24h }}</b>
          <span>近 24 小时上报</span>
        </div>
        <p>日志由客户端在崩溃时自动上传，默认开启且可在客户端设置中关闭；仅包含设备信息与错误堆栈。</p>
      </div>

      <div class="toolbar panel log-toolbar">
        <input
          v-model="search"
          type="search"
          placeholder="搜索错误信息 / 堆栈 / 设备 / 用户昵称…"
          @input="onSearchInput"
        />
        <select v-model="level">
          <option value="">全部级别</option>
          <option value="fatal">致命</option>
          <option value="error">错误</option>
          <option value="warn">警告</option>
          <option value="info">信息</option>
        </select>
        <select v-model="platform">
          <option value="">全部平台</option>
          <option value="android">Android</option>
        </select>
        <select v-model="days">
          <option value="1">最近 1 天</option>
          <option value="7">最近 7 天</option>
          <option value="30">最近 30 天</option>
          <option value="90">最近 90 天</option>
          <option value="">全部时间</option>
        </select>
        <button type="button" class="btn btn-sm" :disabled="loading" @click="load">
          {{ loading ? '刷新中…' : '刷新' }}
        </button>
      </div>

      <div class="data-table panel">
        <div class="data-head log-cols">
          <span>时间</span><span>级别</span><span>应用与设备</span><span>用户</span
          ><span>错误信息</span><span>操作</span>
        </div>
        <div v-if="loading" class="table-loading"><span class="spinner" /> 读取中…</div>
        <div v-for="item in items" :key="item.id" class="data-row log-cols">
          <div class="log-time">
            <strong>{{ formatTime(item.createdAt) }}</strong>
            <small>#{{ item.id }} · 发生 {{ formatTime(item.occurredAt) }}</small>
          </div>
          <span class="log-level" :class="`level-${item.level}`">{{ levelLabel(item.level) }}</span>
          <div class="log-device">
            <strong>{{ item.appVersion || '未知版本' }} · {{ item.platform }}</strong>
            <small>{{ item.deviceModel || '未知设备' }} · {{ item.osVersion || '未知系统' }}</small>
          </div>
          <div class="log-user">
            <template v-if="item.userId">
              <strong>{{ item.nickname || item.username || `#${item.userId}` }}</strong>
              <small>#{{ item.userId }}<template v-if="item.ipLocation"> · {{ item.ipLocation }}</template></small>
            </template>
            <template v-else>
              <strong>未登录 / 访客</strong>
              <small>{{ item.deviceId ? item.deviceId.slice(0, 12) : '无设备标识' }}</small>
            </template>
          </div>
          <div class="log-message">
            <strong>{{ item.kind }}</strong>
            <small>{{ item.message }}</small>
          </div>
          <div class="row-actions">
            <button type="button" @click="openDetail(item)">详情</button>
            <button type="button" class="danger" @click="remove(item)">删除</button>
          </div>
        </div>
        <div v-if="!loading && !items.length" class="table-empty">暂无符合条件的错误日志</div>
      </div>

      <Pagination :page="page" :page-size="pageSize" :total="total" @change="changePage" />
    </div>

    <BaseModal
      :open="detailOpen"
      title="错误详情"
      width="820px"
      @close="detailOpen = false"
    >
      <div v-if="detail" class="log-detail">
        <div class="log-detail-grid">
          <div><span>日志 ID</span><b>#{{ detail.id }}</b></div>
          <div><span>级别</span><b>{{ levelLabel(detail.level) }} / {{ detail.kind }}</b></div>
          <div><span>应用版本</span><b>{{ detail.appVersion || '未知' }}</b></div>
          <div><span>平台</span><b>{{ detail.platform }}</b></div>
          <div><span>设备</span><b>{{ detail.deviceModel || '未知' }}</b></div>
          <div><span>系统</span><b>{{ detail.osVersion || '未知' }}</b></div>
          <div><span>上报时间</span><b>{{ formatTime(detail.createdAt) }}</b></div>
          <div><span>发生时间</span><b>{{ formatTime(detail.occurredAt) }}</b></div>
          <div><span>用户</span><b>{{ detail.userId ? `${detail.nickname || detail.username} (#${detail.userId})` : '未登录 / 访客' }}</b></div>
          <div><span>设备标识</span><b>{{ detail.deviceId || '—' }}</b></div>
          <div><span>IP 属地</span><b>{{ detail.ipLocation || '未知' }}<template v-if="detail.ip"> · {{ detail.ip }}</template></b></div>
          <div><span>上下文</span><b>{{ detail.context ? JSON.stringify(detail.context) : '—' }}</b></div>
        </div>
        <div class="log-detail-block">
          <h4>错误信息</h4>
          <p class="log-detail-message">{{ detail.message }}</p>
        </div>
        <div class="log-detail-block">
          <h4>堆栈</h4>
          <div v-if="detailLoading" class="log-detail-loading">读取堆栈中…</div>
          <pre v-else class="log-stack">{{ detail.stackTrace || '（客户端未上报堆栈）' }}</pre>
        </div>
      </div>
      <template #footer>
        <button type="button" class="btn btn-sm btn-ghost" @click="copyStack">复制堆栈</button>
        <button type="button" class="btn btn-sm" @click="detailOpen = false">关闭</button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped src="../../styles/views/AdminLogsView.css"></style>
