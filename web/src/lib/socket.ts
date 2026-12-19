import { computed, ref, shallowRef } from 'vue'
import { defineStore } from 'pinia'
import { api } from '@/api'
import type { WSTicket } from '@/types'
import { websocketURL } from '@/config/server'

type Handler = (payload: any, meta: { ts: number; type: string }) => void
type BinaryHandler = (data: ArrayBuffer) => void

export const useSocketStore = defineStore('socket', () => {
  const status = ref<'idle' | 'connecting' | 'open' | 'reconnecting' | 'closed'>('idle')
  const latency = ref(0)
  const serverNow = ref(Date.now())
  const clockOffset = ref(0)
  const lastError = ref('')
  const duplicate = ref(false)

  const socket = shallowRef<WebSocket | null>(null)
  const handlers = new Map<string, Set<Handler>>()
  const binaryHandlers = new Set<BinaryHandler>()
  const pending = new Map<string, { resolve: (value: any) => void; reject: (error: Error) => void; timer: number }>()
  let heartbeat: number | undefined
  let reconnectTimer: number | undefined
  let reconnectAttempt = 0
  let manualClose = false
  let connectPromise: Promise<void> | null = null
  let resolveConnect: (() => void) | null = null
  let rejectConnect: ((reason?: unknown) => void) | null = null

  const isOpen = computed(() => status.value === 'open')

  function serverTime() {
    return Date.now() + clockOffset.value
  }

  function on(type: string, handler: Handler) {
    let set = handlers.get(type)
    if (!set) {
      set = new Set()
      handlers.set(type, set)
    }
    set.add(handler)
    return () => {
      set?.delete(handler)
    }
  }

  function emit(type: string, payload: any, ts: number) {
    handlers.get(type)?.forEach((handler) => {
      try {
        handler(payload, { ts, type })
      } catch (error) {
        console.error(`ws handler ${type}`, error)
      }
    })
    handlers.get('*')?.forEach((handler) => handler({ type, payload }, { ts, type }))
  }

  function onBinary(handler: BinaryHandler) {
    binaryHandlers.add(handler)
    return () => binaryHandlers.delete(handler)
  }

  function settleModeResult(payload: any) {
    const item = pending.get(payload?.requestId)
    if (!item) return
    pending.delete(payload.requestId)
    window.clearTimeout(item.timer)
    if (payload.ok) item.resolve(payload.data)
    else item.reject(new Error(payload.error || '实时请求失败'))
  }

  function rejectPending(reason: string) {
    pending.forEach((item) => {
      window.clearTimeout(item.timer)
      item.reject(new Error(reason))
    })
    pending.clear()
  }

  async function request<T>(action: string, payload: Record<string, unknown> = {}): Promise<T> {
    await connect()
    const requestId =
      typeof crypto !== 'undefined' && 'randomUUID' in crypto
        ? crypto.randomUUID()
        : `${Date.now()}-${Math.random().toString(36).slice(2)}`
    return new Promise<T>((resolve, reject) => {
      const timer = window.setTimeout(() => {
        pending.delete(requestId)
        reject(new Error('实时请求超时，请检查连接'))
      }, 25000)
      pending.set(requestId, { resolve, reject, timer })
      if (!send('mode_request', { ...payload, action, requestId })) {
        window.clearTimeout(timer)
        pending.delete(requestId)
        reject(new Error('实时连接尚未就绪'))
      }
    })
  }

  function connect(): Promise<void> {
    if (status.value === 'open') return Promise.resolve()
    if (connectPromise) return connectPromise
    manualClose = false
    status.value = reconnectAttempt > 0 ? 'reconnecting' : 'connecting'
    connectPromise = new Promise<void>((resolve, reject) => {
      resolveConnect = resolve
      rejectConnect = reject
    })
    void openSocket()
    return connectPromise
  }

  async function openSocket() {
    try {
      const ticket: WSTicket = await api.wsTicket()
      if (manualClose) return
      const base = websocketURL()
      const sep = base.includes('?') ? '&' : '?'
      const ws = new WebSocket(`${base}${sep}ticket=${encodeURIComponent(ticket.ticket)}`)
      ws.binaryType = 'arraybuffer'
      socket.value = ws

      ws.onopen = () => {
        status.value = 'open'
        lastError.value = ''
        duplicate.value = false
        reconnectAttempt = 0
        resolveConnect?.()
        resolveConnect = null
        rejectConnect = null
        connectPromise = null
        startHeartbeat()
        emit('open', { ticket }, Date.now())
        send('sync')
      }

      ws.onmessage = (event) => {
        if (typeof event.data !== 'string') {
          const data = event.data instanceof ArrayBuffer ? event.data : null
          if (data) binaryHandlers.forEach((handler) => handler(data))
          return
        }
        try {
          const envelope = JSON.parse(event.data) as {
            type: string
            payload?: any
            ts?: number
          }
          if (envelope.type === 'pong') {
            const now = Date.now()
            const server = Number(envelope.payload?.serverTs || now)
            latency.value = Math.max(0, now - Number(envelope.payload?.clientTs || now))
            serverNow.value = server
            clockOffset.value = server - now
          } else if (envelope.type === 'connected') {
            serverNow.value = Number(envelope.payload?.serverNow || nowMS())
            clockOffset.value = serverNow.value - Date.now()
          } else if (envelope.type === 'online_count') {
            serverNow.value = nowMS()
          } else if (envelope.type === 'mode_result') {
            settleModeResult(envelope.payload)
          }
          emit(envelope.type, envelope.payload, envelope.ts || 0)
        } catch (error) {
          console.warn('ws parse error', error)
        }
      }

      ws.onerror = () => {
        lastError.value = '实时连接异常'
      }

      ws.onclose = (event) => {
        stopHeartbeat()
        socket.value = null
        if (status.value !== 'closed') status.value = 'closed'
        if (event.code === 4001) {
          duplicate.value = true
          emit('duplicate', { code: event.code, reason: event.reason }, Date.now())
        }
        rejectPending('实时连接已关闭')
        emit('close', { code: event.code, reason: event.reason }, Date.now())
        if (connectPromise) {
          const reject = rejectConnect
          connectPromise = null
          resolveConnect = null
          rejectConnect = null
          reject?.(new Error(event.reason || '连接已关闭'))
        }
        if (!manualClose && event.code !== 4001) scheduleReconnect()
      }
    } catch (error) {
      status.value = 'closed'
      lastError.value = error instanceof Error ? error.message : '连接失败'
      const reject = rejectConnect
      connectPromise = null
      resolveConnect = null
      rejectConnect = null
      reject?.(error)
      if (!manualClose) scheduleReconnect()
    }
  }

  function scheduleReconnect() {
    if (reconnectTimer) return
    reconnectAttempt += 1
    const delay = Math.min(10000, 800 * 2 ** Math.min(reconnectAttempt, 4))
    status.value = 'reconnecting'
    reconnectTimer = window.setTimeout(() => {
      reconnectTimer = undefined
      if (!manualClose) void connect()
    }, delay)
  }

  function startHeartbeat() {
    stopHeartbeat()
    heartbeat = window.setInterval(() => {
      send('ping', { clientTs: Date.now() })
    }, 5000)
    send('ping', { clientTs: Date.now() })
  }

  function stopHeartbeat() {
    if (heartbeat) {
      clearInterval(heartbeat)
      heartbeat = undefined
    }
  }

  function send(type: string, payload: Record<string, unknown> | unknown = {}) {
    if (socket.value?.readyState !== WebSocket.OPEN) return false
    socket.value.send(JSON.stringify({ type, payload, ts: Date.now() }))
    return true
  }

  function sendBinary(data: ArrayBuffer) {
    if (socket.value?.readyState !== WebSocket.OPEN) return false
    socket.value.send(data)
    return true
  }

  function disconnect() {
    manualClose = true
    rejectPending('实时连接已断开')
    stopHeartbeat()
    if (reconnectTimer) {
      clearTimeout(reconnectTimer)
      reconnectTimer = undefined
    }
    socket.value?.close(1000, 'bye')
    socket.value = null
    status.value = 'closed'
    connectPromise = null
    resolveConnect = null
    rejectConnect = null
  }

  function resetReconnect() {
    reconnectAttempt = 0
  }

  return {
    status,
    duplicate,
    latency,
    isOpen,
    lastError,
    connect,
    disconnect,
    send,
    sendBinary,
    on,
    onBinary,
    request,
    serverTime,
    resetReconnect,
  }
})

function nowMS() {
  return Date.now()
}
