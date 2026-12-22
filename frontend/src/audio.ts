import { onBeforeUnmount, ref, shallowRef } from 'vue'
import { api, RequestError } from './api'
import type { Interviewer } from './meeting/interviewers'

export function encodeWav(chunks: Float32Array[], rate: number): Blob {
  const samples = new Float32Array(chunks.reduce((n, c) => n + c.length, 0))
  let start = 0
  for (const c of chunks) {
    samples.set(c, start)
    start += c.length
  }
  const length = Math.min(16000 * 180, Math.floor((samples.length * 16000) / rate))
  const data = new DataView(new ArrayBuffer(44 + length * 2))
  const text = (pos: number, value: string) => {
    for (let i = 0; i < value.length; i++) data.setUint8(pos + i, value.charCodeAt(i))
  }
  text(0, 'RIFF')
  data.setUint32(4, 36 + 2 * length, true)
  text(8, 'WAVEfmt ')
  data.setUint32(16, 16, true)
  data.setUint16(20, 1, true)
  data.setUint16(22, 1, true)
  data.setUint32(24, 16000, true)
  data.setUint32(28, 32000, true)
  data.setUint16(32, 2, true)
  data.setUint16(34, 16, true)
  text(36, 'data')
  data.setUint32(40, length * 2, true)
  for (let i = 0; i < length; i++) {
    const begin = Math.floor((i * rate) / 16000)
    const end = Math.max(begin + 1, Math.floor(((i + 1) * rate) / 16000))
    let sum = 0
    for (let pos = begin; pos < end; pos++) sum += samples[pos] || 0
    const value = Math.max(-1, Math.min(1, sum / (end - begin)))
    data.setInt16(44 + i * 2, value < 0 ? value * 32768 : value * 32767, true)
  }
  return new Blob([data.buffer], { type: 'audio/wav' })
}

export type AudioPhase = 'idle' | 'loading' | 'speaking' | 'permission' | 'recording' | 'transcribing'
export type Playback = { element: HTMLAudioElement; audio: Blob }

export function useAudio() {
  const phase = ref<AudioPhase>('idle')
  const playback = shallowRef<Playback>()
  const problem = ref('')
  const seconds = ref(0)
  const level = ref(0)
  let ctx: AudioContext | undefined
  let stream: MediaStream | undefined
  let capture: AudioWorkletNode | undefined
  let input: MediaStreamAudioSourceNode | undefined
  let blocks: Float32Array[] = []
  let timer: number | undefined
  let player: HTMLAudioElement | undefined
  let address = ''
  let request: AbortController | undefined
  let generation = 0
  let hasSignal = false
  // Only cache the most recent interviewer utterance for replay in this component.
  let lastSpeech: { text: string; interviewer?: Interviewer['id']; blob: Blob } | undefined

  function release() {
    if (timer) window.clearInterval(timer)
    stream?.getTracks().forEach((t) => t.stop())
    stream = undefined
    input?.disconnect()
    input = undefined
    capture?.disconnect()
    capture?.port.close()
    capture = undefined
    void ctx?.close().catch(() => {})
    ctx = undefined
    level.value = 0
    blocks = []
  }
  function stop() {
    generation++
    request?.abort()
    request = undefined
    if (player) {
      player.pause()
      player.onended = null
      player.onerror = null
      player.removeAttribute('src')
    }
    player = undefined
    playback.value = undefined
    if (address) URL.revokeObjectURL(address)
    address = ''
    release()
    phase.value = 'idle'
  }
  async function speak(text: string, interviewer?: Interviewer['id']) {
    stop()
    const current = generation
    problem.value = ''
    phase.value = 'loading'
    request = new AbortController()
    const controller = request
    const timeout = window.setTimeout(() => controller.abort(), 10000)
    try {
      const data =
        lastSpeech?.text === text && lastSpeech.interviewer === interviewer
          ? lastSpeech.blob
          : await api<Blob>('/speech/speak', 'POST', { text, interviewer }, controller.signal)
      if (generation !== current) return
      lastSpeech = { text, interviewer, blob: data }
      address = URL.createObjectURL(data)
      player = new Audio(address)
      player.onended = stop
      player.onerror = () => {
        if (current !== generation) return
        problem.value = '音频未能播放，请重听或阅读题目'
        stop()
      }
      await player.play()
      if (generation === current) {
        playback.value = { element: player, audio: data }
        phase.value = 'speaking'
      }
    } catch (e) {
      if (generation !== current) return
      problem.value = controller.signal.aborted
        ? '播报等待时间较长，请重听或直接作答'
        : e instanceof RequestError
          ? e.message
          : '浏览器未自动播放，点击重听或直接作答'
      stop()
    } finally {
      window.clearTimeout(timeout)
    }
  }
  async function record(onLimit: () => void, max = 180) {
    stop()
    const current = generation
    phase.value = 'permission'
    problem.value = ''
    seconds.value = 0
    hasSignal = false
    try {
      if (!navigator.mediaDevices?.getUserMedia) throw new Error()
      const source = await navigator.mediaDevices.getUserMedia({
        audio: { channelCount: 1, echoCancellation: true, noiseSuppression: true }
      })
      if (generation !== current) {
        source.getTracks().forEach((t) => t.stop())
        return
      }
      stream = source
      ctx = new AudioContext()
      await ctx.audioWorklet.addModule('/pcm-capture.js')
      if (current !== generation || !ctx) return
      await ctx.resume()
      if (current !== generation || !ctx) return
      input = ctx.createMediaStreamSource(source)
      capture = new AudioWorkletNode(ctx, 'mockround-capture')
      capture.port.onmessage = (event) => {
        if (current !== generation || typeof event.data === 'string') return
        const chunk: Float32Array = event.data
        if (blocks.length * 2048 < (ctx?.sampleRate || 48000) * max) blocks.push(chunk)
        level.value = Math.min(1, Math.sqrt(chunk.reduce((sum, x) => sum + x * x, 0) / chunk.length) * 7)
        if (level.value > 0.025) hasSignal = true
      }
      input.connect(capture)
      capture.connect(ctx.destination)
      phase.value = 'recording'
      const now = performance.now()
      timer = window.setInterval(() => {
        seconds.value = Math.floor((performance.now() - now) / 1000)
        if (seconds.value >= max) {
          window.clearInterval(timer)
          onLimit()
        }
      }, 200)
    } catch {
      if (current === generation) {
        stop()
        problem.value = '无法启用麦克风，请在浏览器允许访问，或改用文字面试'
      }
    }
  }
  async function finish(test = false): Promise<string> {
    if (!capture || phase.value !== 'recording' || !ctx) return ''
    const current = generation
    phase.value = 'transcribing'
    window.clearInterval(timer)
    input?.disconnect()
    const port = capture.port
    await new Promise<void>((resolve) => {
      const done = (e: MessageEvent) => {
        if (e.data === 'done') resolve()
      }
      port.addEventListener('message', done)
      port.postMessage('flush')
      window.setTimeout(resolve, 200)
    })
    if (current !== generation || !ctx) return ''
    const wav = encodeWav(blocks, ctx.sampleRate)
    release()
    if (test || !hasSignal || wav.size < 3244) {
      stop()
      if (!hasSignal || wav.size < 3244) problem.value = '未检测到清晰的声音，请靠近麦克风再试'
      return problem.value ? '' : '检测到声音，麦克风可用'
    }
    const form = new FormData()
    form.append('audio', wav, 'answer.wav')
    request = new AbortController()
    try {
      const result = await api<{ text: string }>('/speech/transcribe', 'POST', form, request.signal)
      return current === generation ? result.text : ''
    } catch (e) {
      if (current === generation)
        problem.value = e instanceof RequestError ? e.message : '转写未完成，可以重录或改用文字'
      return ''
    } finally {
      if (current === generation) stop()
    }
  }
  onBeforeUnmount(stop)
  return { phase, seconds, level, problem, playback, speak, record, finish, stop }
}
