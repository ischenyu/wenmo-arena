import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { api } from '@/api'
import { useUIStore } from '@/stores/ui'
import type { ClientErrorLog } from '@/types'

export function useAdminLogs() {
  const ui = useUIStore()
  const items = ref<ClientErrorLog[]>([])
  const total = ref(0)
  const last24h = ref(0)
  const page = ref(1)
  const pageSize = 20
  const loading = ref(false)
  const search = ref('')
  const level = ref('')
  const platform = ref('')
  const days = ref('30')
  const detail = ref<ClientErrorLog | null>(null)
  const detailOpen = ref(false)
  const detailLoading = ref(false)
  let searchTimer: number | undefined

  async function load() {
    loading.value = true
    try {
      const result = await api.adminClientLogs({
        page: page.value,
        pageSize,
        search: search.value.trim() || undefined,
        level: level.value || undefined,
        platform: platform.value || undefined,
        days: days.value ? Number(days.value) : undefined,
      })
      items.value = result.items
      total.value = result.total
      last24h.value = result.last24h
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '错误日志加载失败')
    } finally {
      loading.value = false
    }
  }

  function onSearchInput() {
    window.clearTimeout(searchTimer)
    searchTimer = window.setTimeout(() => {
      page.value = 1
      load()
    }, 320)
  }

  function changePage(next: number) {
    if (next < 1) return
    page.value = next
    load()
  }

  async function openDetail(row: ClientErrorLog) {
    detail.value = row
    detailOpen.value = true
    detailLoading.value = true
    try {
      const result = await api.adminClientLog(row.id)
      detail.value = result.log
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '日志详情加载失败')
    } finally {
      detailLoading.value = false
    }
  }

  async function remove(row: ClientErrorLog) {
    if (!window.confirm(`删除这条错误日志？\n${row.message.slice(0, 80)}`)) return
    try {
      await api.adminDeleteClientLog(row.id)
      ui.success('日志已删除')
      if (detailOpen.value && detail.value?.id === row.id) detailOpen.value = false
      await load()
    } catch (error) {
      ui.error(error instanceof Error ? error.message : '删除失败')
    }
  }

  async function copyStack() {
    const text = detail.value?.stackTrace || detail.value?.message || ''
    if (!text) return
    try {
      await navigator.clipboard.writeText(text)
      ui.success('堆栈已复制')
    } catch {
      ui.warning('浏览器不允许复制，请手动选择文本')
    }
  }

  function levelLabel(value: string) {
    return (
      { fatal: '致命', error: '错误', warn: '警告', info: '信息' } as Record<string, string>
    )[value] || value
  }

  watch([level, platform, days], () => {
    page.value = 1
    load()
  })

  onMounted(load)
  onBeforeUnmount(() => window.clearTimeout(searchTimer))

  return {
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
  }
}
