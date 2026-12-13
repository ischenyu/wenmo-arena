import { computed, ref } from 'vue'
import { assetURL } from '@/config/server'

export type MusicTrack = 'lobby' | 'game'

const ENABLED_KEY = 'wenmo.music'
const VOLUME_KEY = 'wenmo.music.volume'

export const musicEnabled = ref(localStorage.getItem(ENABLED_KEY) !== 'off')
export const musicVolume = ref(Number(localStorage.getItem(VOLUME_KEY) || 0.34))
export const currentTrack = ref<MusicTrack>('lobby')
export const musicPlaying = ref(false)

let audio: HTMLAudioElement | null = null
let armed = false
let pending = false

const trackLabels = computed(() => ({
  lobby: '轻松模式',
  game: '提交惊鸿',
}))

function ensureAudio() {
  if (audio) return audio
  audio = new Audio()
  audio.loop = true
  audio.preload = 'auto'
  audio.volume = musicVolume.value
  audio.addEventListener('play', () => (musicPlaying.value = true))
  audio.addEventListener('pause', () => (musicPlaying.value = false))
  return audio
}

function sourceFor(track: MusicTrack) {
  return assetURL(track === 'game' ? '/audio/game.wav' : '/audio/lobby.wav')
}

export function setTrack(track: MusicTrack) {
  currentTrack.value = track
  const el = ensureAudio()
  const next = sourceFor(track)
  if (!el.src.endsWith(next)) {
    el.src = next
  }
  if (musicEnabled.value) void play()
}

export async function play() {
  if (!musicEnabled.value) return
  const el = ensureAudio()
  if (!el.src) el.src = sourceFor(currentTrack.value)
  el.volume = musicVolume.value
  el.muted = false
  try {
    await el.play()
    musicPlaying.value = true
    pending = false
  } catch {
    pending = true
    armAutoplay()
  }
}

export function pause() {
  audio?.pause()
  musicPlaying.value = false
}

export async function toggleMusic() {
  musicEnabled.value = !musicEnabled.value
  localStorage.setItem(ENABLED_KEY, musicEnabled.value ? 'on' : 'off')
  if (musicEnabled.value) await play()
  else pause()
}

export function setVolume(value: number) {
  musicVolume.value = Math.max(0, Math.min(1, value))
  localStorage.setItem(VOLUME_KEY, String(musicVolume.value))
  if (audio) audio.volume = musicVolume.value
}

export function bindMusic(track: MusicTrack) {
  setTrack(track)
  armAutoplay()
}

export function armAutoplay() {
  if (armed) return
  armed = true
  const kick = () => {
    document.removeEventListener('pointerdown', kick, true)
    document.removeEventListener('keydown', kick, true)
    if (musicEnabled.value) void play()
  }
  document.addEventListener('pointerdown', kick, true)
  document.addEventListener('keydown', kick, true)
}

export function musicLabel() {
  return trackLabels.value[currentTrack.value]
}

export { pending as musicPending }
