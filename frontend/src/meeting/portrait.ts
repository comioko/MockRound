import { Mesh, PerspectiveCamera, WebGLRenderer, type Object3D } from 'three'
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js'
import { MeshoptDecoder } from 'three/addons/libs/meshopt_decoder.module.js'
import type { AudioPhase, Playback } from '../audio'
import { speechMotion } from './speechMotion'
import type { Interviewer } from './interviewers'

export type HostState = { phase: AudioPhase | 'thinking'; playback?: Playback; host: Interviewer }

function disposePortrait(root: Object3D) {
  root.traverse((obj) => {
    if (!(obj instanceof Mesh)) return
    obj.geometry.dispose()
    for (const m of [obj.material].flat()) m.dispose()
  })
}

// The GLB has a neck pivot named Head and named facial blend shapes. Keep rendering
// separate from Vue's reactive updates and never drive the mouth from student audio.
export async function attachPortrait(canvas: HTMLCanvasElement, state: HostState, signal: AbortSignal) {
  if (signal.aborted) return false
  const response = await fetch(state.host.model, { signal })
  if (!response.ok) throw new Error('面试官模型加载失败')
  const loader = new GLTFLoader().setMeshoptDecoder(MeshoptDecoder)
  const { scene } = await loader.parseAsync(await response.arrayBuffer(), '')
  if (signal.aborted) {
    disposePortrait(scene)
    return false
  }
  const context = canvas.getContext('webgl2', { alpha: true, antialias: true, powerPreference: 'low-power' })
  if (!context) {
    disposePortrait(scene)
    return false
  }
  const renderer = new WebGLRenderer({ canvas, context, alpha: true, antialias: true })
  const camera = new PerspectiveCamera(23.6, 1.1, 1, 24)
  camera.position.z = 10.9
  camera.setViewOffset(1100, 1000, 0, 108, 1100, 1000)
  const head = scene.getObjectByName('Head')!
  const shapes = new Map<string, ((weight: number) => void)[]>()
  scene.traverse((obj) => {
    if (!(obj instanceof Mesh) || !obj.morphTargetDictionary) return
    for (const [name, index] of Object.entries(obj.morphTargetDictionary)) {
      const setters = shapes.get(name) ?? []
      setters.push((weight) => {
        obj.morphTargetInfluences![index] = weight
      })
      shapes.set(name, setters)
    }
  })
  const shape = (key: string, value: number) => shapes.get(key)?.forEach((apply) => apply(value))
  const motion = window.matchMedia('(prefers-reduced-motion: reduce)')
  const mouth = speechMotion()
  const pulse = (t: number, center: number, width: number) => Math.exp(-(((t - center) / width) ** 2))
  let last = 0
  let lastPhase = state.phase
  let started = performance.now()
  let lowered = 0,
    jaw = 0,
    purse = 0
  function render(ms: number) {
    const speaking = state.phase === 'speaking'
    const listening = state.phase === 'recording'
    if (lastPhase !== state.phase) {
      lastPhase = state.phase
      started = ms
      last = 0
    }
    if (last && ms - last < (speaking ? 31 : motion.matches ? Infinity : 54)) return
    if (document.hidden || context!.isContextLost()) return
    const dt = Math.min(0.08, (ms - last) / 1000)
    last = ms
    const time = ms / 1000
    const elapsed = (ms - started) / 1000
    const animate = motion.matches ? 0 : 1
    const reviewing = state.phase === 'thinking' || state.phase === 'transcribing'
    const note = reviewing
      ? 0.36 + 0.56 * pulse(elapsed % 5, 1.2, 1.1)
      : listening
        ? 0.65 * pulse(elapsed % 13, 5, 0.95)
        : 0
    lowered += (animate * note - lowered) * Math.min(1, dt * 5)
    const { open, round } = mouth(state.playback)
    jaw = speaking ? jaw + (open - jaw) * Math.min(1, dt * 23) : 0
    purse = speaking ? purse + (round - purse) * Math.min(1, dt * 17) : 0
    const nod = listening ? 0.075 * pulse(elapsed % 8.7, 2.1, 0.22) : 0
    const blink = Math.max(
      pulse(time % 9.1, 2.7, 0.083),
      pulse(time % 9.1, 6, 0.081),
      0.55 * pulse(time % 9.1, 6.32, 0.064)
    )
    const breath = Math.sin(time * 1.58)
    head.rotation.set(
      -0.01 + 0.23 * lowered + animate * (0.008 * breath + nod + jaw * 0.02),
      -0.19 * lowered + animate * (0.029 * Math.sin(time * 0.81) + 0.013 * Math.sin(time * 1.25)),
      animate * (0.021 * Math.sin(time * 0.67) - 0.013) + 0.033 * lowered,
      'ZXY'
    )
    scene.position.set(animate * 0.011 * Math.sin(time * 0.62), animate * 0.009 * breath, 0)
    shape('blink', animate * blink)
    shape('lookDown', lowered * (1 - blink))
    shape('focus', listening ? 0.18 : 0)
    shape('raise', speaking ? 0.25 * pulse(elapsed % 4.3, 1.35, 0.48) : 0)
    shape('smile', listening ? 0.27 : 0)
    shape('jawOpen', jaw * 0.85)
    shape('purse', purse * 0.76)
    renderer.render(scene, camera)
  }
  function resize() {
    const height = Math.max(
      1,
      Math.min(1150, Math.round(canvas.clientHeight * Math.min(2, window.devicePixelRatio)))
    )
    renderer.setSize(Math.round(height * 1.1), height, false)
    last = 0
    render(performance.now())
  }
  const observer = new ResizeObserver(resize)
  observer.observe(canvas)
  motion.addEventListener('change', resize, { signal })
  signal.addEventListener(
    'abort',
    () => {
      renderer.setAnimationLoop(null)
      observer.disconnect()
      disposePortrait(scene)
      renderer.dispose()
      if (!context.isContextLost()) renderer.forceContextLoss()
    },
    { once: true }
  )
  resize()
  renderer.setAnimationLoop(render)
  return true
}
