import { ref } from 'vue'

const STORAGE = 'wenmo.sfx'
export const sfxEnabled = ref(localStorage.getItem(STORAGE) !== 'off')

let ctx: AudioContext | null = null

function ensure(): AudioContext | null {
  if (!sfxEnabled.value) return null
  if (!ctx) {
    try {
      ctx = new AudioContext()
    } catch {
      return null
    }
  }
  if (ctx.state === 'suspended') void ctx.resume()
  return ctx
}

function tone(
  frequency: number,
  duration: number,
  options: {
    type?: OscillatorType
    volume?: number
    delay?: number
    slide?: number
    attack?: number
  } = {},
) {
  const audio = ensure()
  if (!audio) return
  const { type = 'sine', volume = 0.06, delay = 0, slide = 0, attack = 0.008 } = options
  const start = audio.currentTime + delay
  const osc = audio.createOscillator()
  const gain = audio.createGain()
  osc.type = type
  osc.frequency.setValueAtTime(frequency, start)
  if (slide)
    osc.frequency.exponentialRampToValueAtTime(Math.max(40, frequency + slide), start + duration)
  gain.gain.setValueAtTime(0.0001, start)
  gain.gain.exponentialRampToValueAtTime(volume, start + attack)
  gain.gain.exponentialRampToValueAtTime(0.0001, start + duration)
  osc.connect(gain).connect(audio.destination)
  osc.start(start)
  osc.stop(start + duration + 0.03)
}

function noise(duration = 0.2, volume = 0.03) {
  const audio = ensure()
  if (!audio) return
  const buffer = audio.createBuffer(1, Math.floor(audio.sampleRate * duration), audio.sampleRate)
  const data = buffer.getChannelData(0)
  for (let i = 0; i < data.length; i++) {
    data[i] = (Math.random() * 2 - 1) * (1 - i / data.length)
  }
  const source = audio.createBufferSource()
  source.buffer = buffer
  const filter = audio.createBiquadFilter()
  filter.type = 'highpass'
  filter.frequency.value = 1200
  const gain = audio.createGain()
  gain.gain.value = volume
  source.connect(filter).connect(gain).connect(audio.destination)
  source.start()
}

export const sfx = {
  unlock() {
    ensure()
  },
  toggle() {
    sfxEnabled.value = !sfxEnabled.value
    localStorage.setItem(STORAGE, sfxEnabled.value ? 'on' : 'off')
    if (sfxEnabled.value) tone(880, 0.12, { volume: 0.04 })
  },
  click() {
    tone(660, 0.06, { volume: 0.025, type: 'triangle' })
  },
  hover() {
    tone(1040, 0.03, { volume: 0.008 })
  },
  join() {
    tone(523.25, 0.18, { volume: 0.04 })
    tone(783.99, 0.22, { volume: 0.04, delay: 0.09 })
  },
  start() {
    ;[392, 523.25, 659.25, 783.99].forEach((f, i) =>
      tone(f, 0.35, { volume: 0.055, delay: i * 0.09, type: 'triangle' }),
    )
    noise(0.45, 0.008)
  },
  correct() {
    ;[659.25, 987.77, 1318.51].forEach((f, i) =>
      tone(f, 0.3, { volume: 0.06, delay: i * 0.07, type: 'sine' }),
    )
  },
  wrong() {
    tone(196, 0.32, { volume: 0.055, type: 'sawtooth', slide: -55 })
    noise(0.12, 0.012)
  },
  reveal() {
    tone(146.83, 0.6, { volume: 0.045, type: 'sine', slide: 73 })
    tone(440, 0.4, { volume: 0.03, delay: 0.08 })
  },
  tick(urgent = false) {
    tone(urgent ? 1046 : 880, 0.05, { volume: urgent ? 0.035 : 0.018, type: 'square' })
  },
  win() {
    ;[523.25, 659.25, 783.99, 1046.5, 1318.51].forEach((f, i) =>
      tone(f, 0.6, { volume: 0.06, delay: i * 0.12, type: 'triangle' }),
    )
  },
  message() {
    tone(880, 0.08, { volume: 0.02 })
  },
}
