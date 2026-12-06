import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { api } from '@/lib/api'
import type { PublicConfig } from '@/types'

export const useAppStore = defineStore('app', () => {
  const config = ref<PublicConfig | null>(null)
  const loading = ref(false)
  const initialized = ref(false)
  const error = ref('')

  const realtimeEnabled = computed(() => config.value?.realtimeEnabled ?? true)
  const isVercel = computed(() => config.value?.deployment === 'vercel')
  const appName = computed(() => config.value?.appName || '语文大比拼')

  async function load() {
    if (initialized.value || loading.value) return
    loading.value = true
    try {
      config.value = await api.publicConfig()
      initialized.value = true
    } catch (err) {
      error.value = err instanceof Error ? err.message : '应用配置加载失败'
    } finally {
      loading.value = false
    }
  }

  return { config, loading, initialized, error, realtimeEnabled, isVercel, appName, load }
})
