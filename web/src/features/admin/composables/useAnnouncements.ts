import { onMounted, reactive, ref } from 'vue'
import { api } from '@/api'
import { useUIStore } from '@/stores/ui'
import type { Announcement, SecurityEvent } from '@/types'

export function useAnnouncements() {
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

  return {
    ui,
    announcements,
    securityEvents,
    loading,
    saving,
    editing,
    form,
    load,
    reset,
    edit,
    save,
    remove,
  }
}
