import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { api } from '@/api'
import { assetURL } from '@/config/server'
import { useSocketStore } from '@/lib/socket'
import { useAuthStore } from '@/stores/auth'
import { useUIStore } from '@/stores/ui'
import type { VoiceParticipant, VoiceRoster } from '@/types'

type VoiceMode = 'p2p' | 'relay'
type PeerStatus = 'new' | 'connecting' | 'connected' | 'failed' | 'closed'

interface PeerState {
  pc: RTCPeerConnection
  pending: RTCIceCandidateInit[]
  status: PeerStatus
  analyser?: AnalyserNode
  source?: MediaStreamAudioSourceNode
  gain?: GainNode
  stream?: MediaStream
  disconnectTimer?: number
}

export const useVoiceStore = defineStore('voice', () => {
  const socket = useSocketStore()
  const auth = useAuthStore()
  const ui = useUIStore()

  const enabled = ref(false)
  const connecting = ref(false)
  const mode = ref<VoiceMode>('p2p')
  const participants = ref<VoiceParticipant[]>([])
  const peerStatus = ref<Record<number, PeerStatus>>({})
  const levels = ref<Record<number, number>>({})
  const micLevel = ref(0)
  const localMuted = ref(false)
  const micAvailable = ref(false)
  const listeningOnly = ref(false)
  const micWarning = ref('')
  const error = ref('')
  const relayActive = ref(false)
  const initialized = ref(false)
  const iceServers = ref<RTCIceServer[]>([])
  const fallbackNotice = ref('')

  let localStream: MediaStream | null = null
  let audioCtx: AudioContext | null = null
  let localAnalyser: AnalyserNode | null = null
  let localAnalyserSource: MediaStreamAudioSourceNode | null = null
  let localSilentGain: GainNode | null = null
  let relaySource: MediaStreamAudioSourceNode | null = null
  let relayNode: AudioWorkletNode | null = null
  let relaySilentGain: GainNode | null = null
  let relayWorkletLoaded = false
  let relaySeq = 0
  let nextRelayAt = 0
  let fallbackTimer: number | undefined
  let levelTimer: number | undefined
  let unsubs: Array<() => void> = []
  const peers = new Map<number, PeerState>()
  const relayLevels = new Map<number, number>()

  const others = computed(() => participants.value.filter((p) => p.userId !== auth.user?.id))
  const connectedPeers = computed(
    () => others.value.filter((p) => peerStatus.value[p.userId] === 'connected').length,
  )
  const isRelay = computed(() => mode.value === 'relay')
  const statusLabel = computed(() => {
    if (!enabled.value) return '语音未开启'
    if (listeningOnly.value) {
      return mode.value === 'relay' ? '只听模式 · 服务器中继' : '只听模式 · 接收 P2P 语音'
    }
    if (mode.value === 'relay') return '服务器中转'
    if (!others.value.length) return '等待伙伴加入语音'
    if (connectedPeers.value === others.value.length)
      return `P2P 直连 ${connectedPeers.value}/${others.value.length}`
    return `正在建立 P2P ${connectedPeers.value}/${others.value.length}`
  })

  function init() {
    if (initialized.value) return
    initialized.value = true
    unsubs = [
      socket.on('voice_roster', (payload: VoiceRoster) => {
        handleRoster(payload)
      }),
      socket.on('voice_signal', (payload: { from: number; data: any }) => {
        void handleSignal(payload.from, payload.data)
      }),
      socket.on('close', () => hardStop('实时连接已断开，语音已停止', true)),
      socket.on('open', () => {
        if (enabled.value) {
          socket.send('voice_join')
          if (mode.value === 'relay') socket.send('voice_mode', { mode: 'relay' })
        }
      }),
      socket.onBinary((data) => handleRelayFrame(data)),
    ]
    window.addEventListener('wenmo:room-left', onRoomLeft)
  }

  function dispose() {
    unsubs.forEach((fn) => fn())
    unsubs = []
    window.removeEventListener('wenmo:room-left', onRoomLeft)
    initialized.value = false
  }

  function onRoomLeft() {
    void disable(false)
  }

  function handleRoster(payload: VoiceRoster) {
    participants.value = payload?.participants || []
    if (!enabled.value) return
    const valid = new Set(others.value.map((p) => p.userId))
    for (const id of peers.keys()) {
      if (!valid.has(id)) closePeer(id)
    }
    if (mode.value === 'relay') {
      if (!relayNode) void startRelayCapture()
      return
    }
    connectAllPeers()
    if (others.value.length) {
      checkAllConnected()
      if (connectedPeers.value < others.value.length) armFallback(8500)
    }
  }

  async function enable() {
    if (enabled.value || connecting.value) return
    if (!socket.isOpen) {
      ui.error('实时连接尚未就绪，请稍后再试')
      return
    }
    connecting.value = true
    error.value = ''
    micWarning.value = ''
    micAvailable.value = false
    listeningOnly.value = false
    localMuted.value = false

    // 麦克风不是硬性条件：没有麦克风、没有权限或非安全上下文时，
    // 仍然可以加入语音只听别人说话，也可以接收服务器中转音频。
    if (navigator.mediaDevices?.getUserMedia) {
      try {
        localStream = await navigator.mediaDevices.getUserMedia({
          audio: {
            echoCancellation: true,
            noiseSuppression: true,
            autoGainControl: true,
            channelCount: 1,
          },
          video: false,
        })
        micAvailable.value = true
      } catch (err) {
        micWarning.value = permissionMessage(err)
      }
    } else {
      micWarning.value = window.isSecureContext
        ? '当前浏览器不支持麦克风采集，已进入只听模式'
        : '非 HTTPS 环境无法使用麦克风，已进入只听模式'
    }

    try {
      const rtcSupported = typeof RTCPeerConnection !== 'undefined'
      if (rtcSupported) {
        try {
          const ice = await api.voiceICE()
          iceServers.value = ice.iceServers || []
        } catch {
          // ICE 配置失败不应阻断语音；使用公共 STUN，仍可走中转。
          iceServers.value = [{ urls: ['stun:stun.l.google.com:19302'] }]
        }
      } else {
        iceServers.value = []
      }
      ensureAudioContext()
      startLocalAnalyser()
      enabled.value = true
      mode.value = rtcSupported ? 'p2p' : 'relay'
      listeningOnly.value = !localStream
      localMuted.value = !localStream
      startLevelLoop()
      socket.send('voice_join')
      if (mode.value === 'relay') socket.send('voice_mode', { mode: 'relay' })
      if (localStream) {
        armFallback(9000)
        ui.success('麦克风已开启，正在尝试 P2P 直连')
      } else {
        ui.warning(micWarning.value || '没有可用的麦克风，已进入只听模式')
      }
    } catch (err) {
      const message = permissionMessage(err)
      error.value = message
      ui.error(message)
      await disable(false)
    } finally {
      connecting.value = false
    }
  }

  async function disable(notifyServer = true) {
    if (notifyServer && socket.isOpen && enabled.value) socket.send('voice_leave')
    hardStop('', false)
  }

  function hardStop(message: string, showToast = true) {
    if (fallbackTimer) window.clearTimeout(fallbackTimer)
    fallbackTimer = undefined
    stopLevelLoop()
    closeAllPeers()
    stopRelayCapture()
    if (localStream) {
      localStream.getTracks().forEach((track) => track.stop())
      localStream = null
    }
    if (localAnalyserSource) {
      try {
        localAnalyserSource.disconnect()
      } catch {
        /* ignore */
      }
    }
    localAnalyserSource = null
    localAnalyser = null
    localSilentGain = null
    if (audioCtx) {
      void audioCtx.close().catch(() => undefined)
    }
    audioCtx = null
    relayWorkletLoaded = false
    enabled.value = false
    connecting.value = false
    relayActive.value = false
    mode.value = 'p2p'
    participants.value = []
    peerStatus.value = {}
    levels.value = {}
    micLevel.value = 0
    localMuted.value = false
    micAvailable.value = false
    listeningOnly.value = false
    micWarning.value = ''
    if (message) {
      error.value = message
      if (showToast) ui.warning(message)
    }
  }

  function ensureAudioContext(): AudioContext {
    if (audioCtx) return audioCtx
    try {
      audioCtx = new AudioContext({ sampleRate: 16000, latencyHint: 'interactive' })
    } catch {
      audioCtx = new AudioContext()
    }
    if (audioCtx.state === 'suspended') void audioCtx.resume()
    return audioCtx
  }

  function startLocalAnalyser() {
    if (!audioCtx || !localStream) return
    localAnalyserSource = audioCtx.createMediaStreamSource(localStream)
    localAnalyser = audioCtx.createAnalyser()
    localAnalyser.fftSize = 512
    localSilentGain = audioCtx.createGain()
    localSilentGain.gain.value = 0
    localAnalyserSource
      .connect(localAnalyser)
      .connect(localSilentGain)
      .connect(audioCtx.destination)
  }

  function startLevelLoop() {
    if (levelTimer) return
    levelTimer = window.setInterval(() => {
      if (!audioCtx) return
      if (localAnalyser) {
        const data = new Float32Array(localAnalyser.fftSize)
        localAnalyser.getFloatTimeDomainData(data)
        micLevel.value = localMuted.value ? 0 : rms(data)
      }
      for (const [id, peer] of peers) {
        if (!peer.analyser) continue
        const data = new Float32Array(peer.analyser.fftSize)
        peer.analyser.getFloatTimeDomainData(data)
        setLevel(id, rms(data) * 2.2)
      }
      for (const [id, value] of relayLevels) {
        const next = value * 0.78
        if (next < 0.008) relayLevels.delete(id)
        else relayLevels.set(id, next)
        setLevel(id, next)
      }
    }, 110)
  }

  function stopLevelLoop() {
    if (levelTimer) window.clearInterval(levelTimer)
    levelTimer = undefined
  }

  function setLevel(id: number, value: number) {
    levels.value = { ...levels.value, [id]: Math.min(1, Math.max(0, value)) }
  }

  async function handleSignal(from: number, data: any) {
    if (!enabled.value || !data || mode.value !== 'p2p') return
    const participant = participants.value.find((p) => p.userId === from)
    if (!participant) return
    let peer = peers.get(from)
    if (!peer) {
      peer = createPeer(from, false)
    }
    try {
      if (data.kind === 'offer') {
        if (peer.pc.signalingState !== 'stable') return
        await peer.pc.setRemoteDescription(new RTCSessionDescription(data.sdp))
        await flushCandidates(peer)
        const answer = await peer.pc.createAnswer()
        await peer.pc.setLocalDescription(answer)
        sendSignal(from, { kind: 'answer', sdp: peer.pc.localDescription })
      } else if (data.kind === 'answer') {
        if (peer.pc.signalingState !== 'have-local-offer') return
        await peer.pc.setRemoteDescription(new RTCSessionDescription(data.sdp))
        await flushCandidates(peer)
      } else if (data.kind === 'ice' && data.candidate) {
        if (peer.pc.remoteDescription) {
          await peer.pc.addIceCandidate(new RTCIceCandidate(data.candidate))
        } else {
          peer.pending.push(data.candidate)
        }
      }
    } catch (err) {
      console.warn('voice signal', err)
      peerStatus.value = { ...peerStatus.value, [from]: 'failed' }
      scheduleFallback(1200)
    }
  }

  function createPeer(userId: number, initiate: boolean): PeerState {
    const pc = new RTCPeerConnection({
      iceServers: iceServers.value,
      iceCandidatePoolSize: 4,
    })
    const state: PeerState = { pc, pending: [], status: 'new' }
    peers.set(userId, state)
    peerStatus.value = { ...peerStatus.value, [userId]: 'new' }
    if (localStream) {
      for (const track of localStream.getAudioTracks()) pc.addTrack(track, localStream)
    }
    pc.onicecandidate = (event) => {
      if (event.candidate) {
        sendSignal(userId, { kind: 'ice', candidate: event.candidate.toJSON() })
      }
    }
    pc.ontrack = (event) => {
      const stream = event.streams[0] || new MediaStream([event.track])
      state.stream = stream
      attachRemoteAudio(userId, state, stream)
    }
    pc.onconnectionstatechange = () => {
      const next = pc.connectionState
      if (next === 'connected') {
        state.status = 'connected'
        peerStatus.value = { ...peerStatus.value, [userId]: 'connected' }
        if (state.disconnectTimer) window.clearTimeout(state.disconnectTimer)
        checkAllConnected()
      } else if (next === 'connecting') {
        peerStatus.value = { ...peerStatus.value, [userId]: 'connecting' }
      } else if (next === 'failed') {
        peerStatus.value = { ...peerStatus.value, [userId]: 'failed' }
        scheduleFallback(400)
      } else if (next === 'disconnected') {
        peerStatus.value = { ...peerStatus.value, [userId]: 'connecting' }
        if (state.disconnectTimer) window.clearTimeout(state.disconnectTimer)
        state.disconnectTimer = window.setTimeout(() => {
          if (state.pc.connectionState !== 'connected' && mode.value === 'p2p') {
            scheduleFallback(200)
          }
        }, 2500)
      }
    }
    if (initiate) {
      void makeOffer(userId, state)
    }
    return state
  }

  async function makeOffer(userId: number, state: PeerState) {
    try {
      peerStatus.value = { ...peerStatus.value, [userId]: 'connecting' }
      const offer = await state.pc.createOffer({ offerToReceiveAudio: true })
      await state.pc.setLocalDescription(offer)
      sendSignal(userId, { kind: 'offer', sdp: state.pc.localDescription })
    } catch (err) {
      console.warn('voice offer', err)
      peerStatus.value = { ...peerStatus.value, [userId]: 'failed' }
      scheduleFallback(800)
    }
  }

  async function flushCandidates(state: PeerState) {
    while (state.pending.length) {
      const candidate = state.pending.shift()
      if (candidate) {
        try {
          await state.pc.addIceCandidate(new RTCIceCandidate(candidate))
        } catch {
          /* ignore stale candidate */
        }
      }
    }
  }

  function attachRemoteAudio(userId: number, state: PeerState, stream: MediaStream) {
    if (!audioCtx) return
    if (state.source) {
      try {
        state.source.disconnect()
      } catch {
        /* ignore */
      }
    }
    state.source = audioCtx.createMediaStreamSource(stream)
    state.analyser = audioCtx.createAnalyser()
    state.analyser.fftSize = 512
    state.gain = audioCtx.createGain()
    state.gain.gain.value = 1.15
    state.source.connect(state.analyser).connect(state.gain).connect(audioCtx.destination)
    setLevel(userId, 0)
  }

  function sendSignal(target: number, data: Record<string, unknown>) {
    if (!socket.isOpen) return
    socket.send('voice_signal', { target, data })
  }

  function checkAllConnected() {
    const targetIds = others.value.map((p) => p.userId)
    if (!targetIds.length) return
    if (targetIds.every((id) => peerStatus.value[id] === 'connected')) {
      if (fallbackTimer) window.clearTimeout(fallbackTimer)
      fallbackTimer = undefined
      fallbackNotice.value = ''
    }
  }

  function armFallback(delay = 8500) {
    if (!enabled.value || mode.value !== 'p2p') return
    if (fallbackTimer) window.clearTimeout(fallbackTimer)
    fallbackTimer = window.setTimeout(() => {
      fallbackTimer = undefined
      if (!enabled.value || mode.value !== 'p2p') return
      const targets = others.value
      if (!targets.length) return
      if (targets.every((p) => peerStatus.value[p.userId] === 'connected')) return
      void switchToRelay('P2P 直连未建立，已自动切换服务器中转', true)
    }, delay)
  }

  function scheduleFallback(delay: number) {
    if (!enabled.value || mode.value !== 'p2p') return
    if (fallbackTimer) window.clearTimeout(fallbackTimer)
    fallbackTimer = window.setTimeout(() => {
      fallbackTimer = undefined
      if (!enabled.value || mode.value !== 'p2p') return
      const targets = others.value
      if (targets.length && targets.every((p) => peerStatus.value[p.userId] === 'connected')) return
      if (!targets.length) return
      void switchToRelay('P2P 链路不稳定，已切换服务器中转', true)
    }, delay)
  }

  async function switchToRelay(message = '已切换服务器中转', notify = true) {
    if (!enabled.value) return
    if (mode.value === 'relay') return
    mode.value = 'relay'
    closeAllPeers()
    await startRelayCapture()
    relayActive.value = true
    socket.send('voice_mode', { mode: 'relay' })
    fallbackNotice.value = message
    if (notify) ui.warning(message)
  }

  async function switchToP2P() {
    if (!enabled.value) return
    mode.value = 'p2p'
    relayActive.value = false
    stopRelayCapture()
    socket.send('voice_mode', { mode: 'p2p' })
    connectAllPeers()
    armFallback(8500)
    fallbackNotice.value = ''
    ui.toast('正在重新尝试 P2P 直连', 'info')
  }

  function connectAllPeers() {
    if (!enabled.value || mode.value !== 'p2p' || !localStream) return
    for (const participant of others.value) {
      if (peers.has(participant.userId)) continue
      const shouldInitiate = (auth.user?.id || 0) < participant.userId
      createPeer(participant.userId, shouldInitiate)
    }
  }

  async function startRelayCapture() {
    if (!localStream) return
    const ctx = ensureAudioContext()
    if (!relayWorkletLoaded) {
      try {
        await ctx.audioWorklet.addModule(assetURL('/audio/pcm-worklet.js'))
        relayWorkletLoaded = true
      } catch (err) {
        console.warn('worklet load', err)
        error.value = '服务器中转音频初始化失败'
        return
      }
    }
    stopRelayCapture()
    relaySource = ctx.createMediaStreamSource(localStream)
    relayNode = new AudioWorkletNode(ctx, 'wenmo-pcm')
    relaySilentGain = ctx.createGain()
    relaySilentGain.gain.value = 0
    relayNode.port.onmessage = (event) => {
      const payload = event.data
      if (!payload || payload.type !== 'pcm') return
      if (!enabled.value || mode.value !== 'relay' || localMuted.value) return
      const pcm = payload.pcm as ArrayBuffer
      const header = new ArrayBuffer(10)
      const bytes = new Uint8Array(header)
      bytes[0] = 0x56
      bytes[1] = 0x4d
      bytes[2] = 1
      bytes[3] = 0
      new DataView(header).setUint32(4, relaySeq++, true)
      bytes[8] = 0
      const packet = new Uint8Array(10 + pcm.byteLength)
      packet.set(new Uint8Array(header), 0)
      packet.set(new Uint8Array(pcm), 10)
      socket.sendBinary(packet.buffer)
      micLevel.value = Math.min(1, Number(payload.level || 0) * 3)
    }
    relaySource.connect(relayNode).connect(relaySilentGain).connect(ctx.destination)
    relayActive.value = true
  }

  function stopRelayCapture() {
    if (relayNode) {
      relayNode.port.onmessage = null
      try {
        relayNode.disconnect()
      } catch {
        /* ignore */
      }
    }
    if (relaySource) {
      try {
        relaySource.disconnect()
      } catch {
        /* ignore */
      }
    }
    if (relaySilentGain) {
      try {
        relaySilentGain.disconnect()
      } catch {
        /* ignore */
      }
    }
    relayNode = null
    relaySource = null
    relaySilentGain = null
    relayActive.value = false
  }

  function handleRelayFrame(data: ArrayBuffer) {
    if (!enabled.value || data.byteLength <= 10) return
    const bytes = new Uint8Array(data)
    if (bytes[0] !== 0x56 || bytes[1] !== 0x4d || bytes[2] !== 1) return
    const slot = bytes[3]
    const sender = participants.value.find((p) => p.slot === slot)
    if (!sender || sender.userId === auth.user?.id) return
    if (mode.value === 'p2p' && sender.mode === 'p2p') return
    const ctx = ensureAudioContext()
    if (!ctx) return
    if (ctx.state === 'suspended') void ctx.resume()
    const pcmBytes = data.byteLength - 10
    if (pcmBytes < 2) return
    const int16 = new Int16Array(data, 10, Math.floor(pcmBytes / 2))
    const floats = new Float32Array(int16.length)
    let sum = 0
    for (let i = 0; i < int16.length; i++) {
      const value = (int16[i] ?? 0) / 32768
      floats[i] = value
      sum += value * value
    }
    const level = Math.sqrt(sum / int16.length) * 3
    relayLevels.set(sender.userId, Math.min(1, level))
    const buffer = ctx.createBuffer(1, floats.length, 16000)
    buffer.copyToChannel(floats, 0)
    const source = ctx.createBufferSource()
    source.buffer = buffer
    const gain = ctx.createGain()
    gain.gain.value = 1.2
    source.connect(gain).connect(ctx.destination)
    const now = ctx.currentTime
    if (nextRelayAt < now + 0.03 || nextRelayAt > now + 0.45) nextRelayAt = now + 0.06
    source.start(nextRelayAt)
    nextRelayAt += buffer.duration
  }

  function closePeer(userId: number) {
    const state = peers.get(userId)
    if (!state) return
    if (state.disconnectTimer) window.clearTimeout(state.disconnectTimer)
    try {
      state.source?.disconnect()
      state.analyser?.disconnect()
      state.gain?.disconnect()
    } catch {
      /* ignore */
    }
    try {
      state.pc.close()
    } catch {
      /* ignore */
    }
    peers.delete(userId)
    const nextStatus = { ...peerStatus.value }
    delete nextStatus[userId]
    peerStatus.value = nextStatus
    const nextLevels = { ...levels.value }
    delete nextLevels[userId]
    levels.value = nextLevels
  }

  function closeAllPeers() {
    for (const id of peers.keys()) closePeer(id)
    peers.clear()
    peerStatus.value = {}
    levels.value = {}
  }

  function toggleMute() {
    if (!enabled.value) return
    if (!localStream) {
      ui.toast('当前是只听模式，没有可静音的麦克风', 'info', 1800)
      return
    }
    localMuted.value = !localMuted.value
    if (localStream) {
      localStream.getAudioTracks().forEach((track) => (track.enabled = !localMuted.value))
    }
    relayNode?.port.postMessage({ type: 'mute', value: localMuted.value })
    if (localMuted.value) micLevel.value = 0
    ui.toast(localMuted.value ? '麦克风已静音' : '麦克风已恢复', 'info', 1600)
  }

  function permissionMessage(err: unknown) {
    const name = (err as DOMException)?.name
    if (name === 'NotAllowedError') return '麦克风权限被拒绝，请在浏览器地址栏允许麦克风'
    if (name === 'NotFoundError') return '没有检测到可用的麦克风'
    if (name === 'NotReadableError') return '麦克风正被其他应用占用'
    return '麦克风开启失败，请检查浏览器权限'
  }

  return {
    enabled,
    connecting,
    mode,
    participants,
    peerStatus,
    levels,
    micLevel,
    localMuted,
    micAvailable,
    listeningOnly,
    micWarning,
    error,
    relayActive,
    isRelay,
    statusLabel,
    others,
    connectedPeers,
    fallbackNotice,
    init,
    dispose,
    enable,
    disable,
    switchToRelay,
    switchToP2P,
    toggleMute,
  }
})

function rms(data: Float32Array) {
  let sum = 0
  for (let i = 0; i < data.length; i++) {
    const v = data[i] ?? 0
    sum += v * v
  }
  return Math.sqrt(sum / data.length)
}
