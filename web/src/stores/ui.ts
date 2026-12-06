import { ref } from 'vue'
import { defineStore } from 'pinia'

export type ToastLevel = 'info' | 'success' | 'error' | 'warning'

export interface ToastItem {
  id: number
  message: string
  level: ToastLevel
}

let nextId = 1

export const useUIStore = defineStore('ui', () => {
  const toasts = ref<ToastItem[]>([])
  const globalLoading = ref(false)

  function toast(message: string, level: ToastLevel = 'info', duration = 3200) {
    const id = nextId++
    toasts.value.push({ id, message, level })
    window.setTimeout(() => dismiss(id), duration)
    return id
  }

  function success(message: string) {
    return toast(message, 'success')
  }

  function error(message: string) {
    return toast(message, 'error', 4200)
  }

  function warning(message: string) {
    return toast(message, 'warning')
  }

  function dismiss(id: number) {
    const index = toasts.value.findIndex((item) => item.id === id)
    if (index >= 0) toasts.value.splice(index, 1)
  }

  return { toasts, globalLoading, toast, success, error, warning, dismiss }
})
