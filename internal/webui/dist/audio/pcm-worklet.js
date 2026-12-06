class PCMProcessor extends AudioWorkletProcessor {
  constructor() {
    super()
    this.nativeNeeded = Math.max(160, Math.round(sampleRate * 0.02))
    this.buffer = new Float32Array(this.nativeNeeded * 2)
    this.length = 0
    this.muted = false
    this.port.onmessage = (event) => {
      if (event.data && event.data.type === 'mute') {
        this.muted = !!event.data.value
      }
    }
  }

  push(sample) {
    if (this.length >= this.buffer.length) {
      const next = new Float32Array(this.buffer.length * 2)
      next.set(this.buffer)
      this.buffer = next
    }
    this.buffer[this.length++] = sample
  }

  emitFrame() {
    const targetSamples = 320
    const pcm = new Int16Array(targetSamples)
    let sum = 0
    for (let i = 0; i < targetSamples; i++) {
      const start = Math.floor((i * this.nativeNeeded) / targetSamples)
      const end = Math.max(start + 1, Math.floor(((i + 1) * this.nativeNeeded) / targetSamples))
      let acc = 0
      for (let j = start; j < end; j++) acc += this.buffer[j]
      const value = acc / (end - start)
      const clamped = Math.max(-1, Math.min(1, value))
      pcm[i] = clamped < 0 ? clamped * 0x8000 : clamped * 0x7fff
      sum += clamped * clamped
    }
    const level = Math.sqrt(sum / targetSamples)
    this.port.postMessage({ type: 'pcm', pcm: pcm.buffer, level }, [pcm.buffer])
    this.buffer.copyWithin(0, this.nativeNeeded, this.length)
    this.length -= this.nativeNeeded
  }

  process(inputs) {
    const input = inputs[0]
    if (!input || !input[0]) return true
    const channel = input[0]
    for (let i = 0; i < channel.length; i++) {
      this.push(channel[i])
    }
    if (this.muted) {
      while (this.length >= this.nativeNeeded) {
        this.buffer.copyWithin(0, this.nativeNeeded, this.length)
        this.length -= this.nativeNeeded
      }
      return true
    }
    while (this.length >= this.nativeNeeded) {
      this.emitFrame()
    }
    return true
  }
}

registerProcessor('wenmo-pcm', PCMProcessor)
