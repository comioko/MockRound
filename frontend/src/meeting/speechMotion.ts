import type { Playback } from '../audio'

// Analyze only the synthesized question. Decoding a copy keeps normal playback working
// even if Web Audio is blocked. Position always comes from the actual media clock.
const rate = 16000
const fps = 30
const cache = new WeakMap<Blob, Promise<Float32Array>>()

async function envelope(audio: Blob) {
  const context = new OfflineAudioContext(1, 1, rate)
  const decoded = await context.decodeAudioData(await audio.arrayBuffer())
  const samples = decoded.getChannelData(0)
  const frames = Math.ceil((samples.length * fps) / rate)
  const values = new Float32Array(frames * 2)
  for (let i = 0; i < frames; i++) {
    const from = Math.floor((i * rate) / fps)
    const to = Math.min(Math.floor(((i + 1) * rate) / fps), samples.length)
    let energy = 0
    let treble = 0
    for (let j = from; j < to; j++) {
      energy += samples[j] ** 2
      if (j > from) treble += (samples[j] - samples[j - 1]) ** 2
    }
    values[2 * i] = Math.sqrt(energy / (to - from))
    // Approximate lip rounding on voiced, low frequency sounds.
    values[2 * i + 1] = Math.max(0, Math.min(1, 1.12 - (treble * 2.8) / (energy + 0.0001)))
  }
  const volume = values.filter((_, i) => i % 2 === 0).sort()
  const peak = Math.max(0.01, volume[Math.floor(frames * 0.95)])
  for (let i = 0; i < values.length; i += 2) {
    values[i] = Math.min(1, (values[i] / peak) ** 0.72)
    values[i + 1] *= values[i]
  }
  return values
}

export function speechMotion() {
  let current: Playback | undefined
  let samples: Float32Array | undefined
  return (source: Playback | undefined) => {
    if (source !== current) {
      current = source
      samples = undefined
      if (source) {
        const data = cache.get(source.audio) ?? envelope(source.audio)
        cache.set(source.audio, data)
        data
          .then((values) => {
            if (current === source) samples = values
          })
          .catch(() => {
            // Captions and audio are independent of mouth animation.
          })
      }
    }
    if (!source || source.element.paused || !samples) return { open: 0, round: 0 }
    const index = Math.floor(source.element.currentTime * fps) * 2
    return { open: samples[index] ?? 0, round: samples[index + 1] ?? 0 }
  }
}
