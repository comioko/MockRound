<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, ref, watch, nextTick } from 'vue'
import {
  Captions,
  CaptionsOff,
  Ellipsis,
  Keyboard,
  LogOut,
  Maximize,
  Mic,
  Minimize,
  PhoneOff,
  RotateCcw,
  Send,
  SkipForward,
  Square,
  Video,
  VideoOff,
  Volume2,
  VolumeX,
  X,
  FileText,
  CircleStop,
  RefreshCw,
  AudioLines,
  ChevronDown
} from '@lucide/vue'
import type { useAudio } from '../audio'
import { api } from '../api'
import { interviewName, kinds, type Screen, type Services } from '../interviews'
import InterviewHost from './InterviewHost.vue'
import { useCamera } from './camera'
import type { Interviewer } from './interviewers'
import './meeting.css'

const props = defineProps<{
  screen: Screen
  host: Interviewer
  audio: ReturnType<typeof useAudio>
  voice: boolean
  busy: boolean
  lost: boolean
  wasVoice: boolean
}>()
const emit = defineEmits<{
  listen: []
  toggleVoice: []
  send: [action: 'ANSWER' | 'SKIP' | 'END' | 'RECOVER']
  sync: []
  leave: []
}>()
const answer = defineModel<string>('answer', { required: true })
const typed = defineModel<boolean>('typed', { required: true })
const { phase, problem, seconds, level, playback, speak, stop } = props.audio
const video = ref<HTMLVideoElement>()
const { camera, cameraError, closeCamera, toggleCamera } = useCamera(video)
const root = ref<HTMLElement>()
const more = ref<HTMLElement>()
const menu = ref(false)
const full = ref(false)
const speechAvailable = ref(props.voice)
const captions = ref(true)
const details = ref<HTMLDialogElement>()
const endDialog = ref<HTMLDialogElement>()
const editor = ref<HTMLTextAreaElement>()
const prompt = ref<HTMLElement>()
const clipped = ref(false)
const elapsed = ref(0)
let timer: number | undefined
const playing = computed(() => phase.value === 'speaking' || phase.value === 'loading')
const recording = computed(() => phase.value === 'recording')
const waiting = computed(() => props.busy || props.screen.session.stage === 'GRADING')
const phaseName = computed(() => (waiting.value ? 'thinking' : phase.value))
const pending = computed(() => phase.value === 'permission' || phase.value === 'transcribing')
const editing = computed(() => typed.value && !recording.value && !pending.value && !waiting.value)
const canSend = computed(() => !waiting.value && !!answer.value.trim() && answer.value.length <= 4000)
const progress = computed(() => {
  const { session, position, followNumber } = props.screen
  if (session.stage === 'GRADING') return '已保存本轮回答'
  if (session.stage === 'INTRO') return '自我介绍'
  if (session.stage === 'PROJECT') return '项目经历'
  const current = session.kind === 'TECH' ? '主问题 ' + position + ' / ' + session.count : kinds[session.kind]
  return current + (followNumber ? ' · 追问 ' + followNumber : '')
})
const status = computed(() => {
  if (waiting.value) return '面试官正在思考'
  if (phase.value === 'loading') return '准备播报'
  if (phase.value === 'speaking') return '面试官正在提问'
  if (phase.value === 'permission') return '等待麦克风授权'
  if (phase.value === 'transcribing') return '正在转写'
  if (recording.value) return '正在录音 ' + duration(seconds.value) + ' / 03:00'
  if (props.wasVoice) return '请核对转写'
  return typed.value ? '文字作答' : '轮到你回答'
})
const micLabel = computed(() =>
  recording.value ? '结束回答' : pending.value ? '取消' : props.wasVoice ? '重新录音' : '开始回答'
)
const cameraLabel = computed(() =>
  camera.value === 'on' ? '关闭摄像头' : camera.value === 'pending' ? '取消开启摄像头' : '开启摄像头'
)
const fullAvailable = document.fullscreenEnabled
function duration(value: number) {
  return [Math.floor(value / 60), value % 60].map((n) => n.toString().padStart(2, '0')).join(':')
}
function fullscreenChanged() {
  full.value = !!document.fullscreenElement
}
async function toggleFull() {
  try {
    if (document.fullscreenElement) await document.exitFullscreen()
    else await root.value?.requestFullscreen()
  } catch {
    problem.value = '浏览器未允许全屏，仍可在当前窗口继续面试。'
  }
}
function outside(event: Event) {
  if (!more.value?.contains(event.target as Node)) menu.value = false
}
function closeMenu() {
  if (!menu.value) return
  menu.value = false
  more.value?.querySelector('button')?.focus()
}
function compose() {
  if (playing.value) stop()
  typed.value = true
  captions.value = true
  void nextTick(() => editor.value?.focus())
}
function submit() {
  if (canSend.value && editing.value) emit('send', 'ANSWER')
}
function requestEnd() {
  if (playing.value || phase.value === 'permission') stop()
  endDialog.value?.showModal()
}
function end() {
  closeCamera()
  emit('send', 'END')
}
function repeat() {
  if (playing.value) return stop()
  void speak(props.screen.prompt, props.host.id)
}
watch(
  () => props.screen.roundId,
  () => {
    menu.value = false
    details.value?.close()
  }
)
watch(prompt, (element, _, onCleanup) => {
  clipped.value = false
  if (!element) return
  const observer = new ResizeObserver(() => {
    clipped.value = element.scrollHeight > element.clientHeight + 1
  })
  observer.observe(element)
  onCleanup(() => observer.disconnect())
})
watch([problem, () => props.voice], () => {
  if (problem.value || !props.voice) captions.value = true
})
onMounted(() => {
  const opened = performance.now()
  timer = window.setInterval(() => {
    elapsed.value = Math.floor((performance.now() - opened) / 1000)
  }, 1000)
  document.addEventListener('fullscreenchange', fullscreenChanged)
  document.addEventListener('click', outside)
  document.addEventListener('focusin', outside)
  if (!props.voice)
    void api<Services>('/services')
      .then((s) => {
        speechAvailable.value = s.speech
      })
      .catch(() => {})
})
onBeforeUnmount(() => {
  window.clearInterval(timer)
  document.removeEventListener('fullscreenchange', fullscreenChanged)
  document.removeEventListener('click', outside)
  document.removeEventListener('focusin', outside)
})
</script>

<template>
  <section
    ref="root"
    class="meeting"
    :class="{ 'with-editor': editing, 'camera-on': camera === 'on' }"
    aria-label="视频面试室"
    @keydown.esc="closeMenu"
  >
    <header class="meeting-top">
      <div class="meeting-brand">
        <div class="logo">
          <img src="/mark.svg" alt="" />
          <span>MockRound</span>
        </div>
        <h1>{{ interviewName(screen.session) }}</h1>
      </div>
      <div class="call-time" title="本次通话时长">
        <i></i>
        <time>{{ duration(elapsed) }}</time>
      </div>
      <div class="meeting-tools">
        <button
          v-if="speechAvailable"
          :aria-label="voice ? '关闭自动播报' : '开启自动播报'"
          :title="voice ? '关闭自动播报' : '开启自动播报'"
          @click="emit('toggleVoice')"
          :disabled="recording || pending || waiting"
        >
          <Volume2 v-if="voice" />
          <VolumeX v-else />
        </button>
        <button
          v-if="fullAvailable"
          :aria-label="full ? '退出全屏' : '进入全屏'"
          :title="full ? '退出全屏' : '进入全屏'"
          @click="toggleFull"
        >
          <Minimize v-if="full" />
          <Maximize v-else />
        </button>
        <div class="meeting-options" ref="more">
          <button aria-label="更多操作" title="更多操作" :aria-expanded="menu" @click="menu = !menu">
            <Ellipsis />
          </button>
          <div class="meeting-actions" v-if="menu" @click="closeMenu">
            <button v-if="voice" :disabled="waiting || recording || pending" @click="emit('send', 'SKIP')">
              <SkipForward />
              跳过本轮
            </button>
            <button :disabled="busy || recording" @click="emit('leave')">
              <LogOut />
              暂时离开
            </button>
          </div>
        </div>
      </div>
    </header>
    <div class="meeting-stage">
      <InterviewHost :host="host" :phase="phaseName" :playback="playback" />
      <div class="stage-top">
        <div class="nameplate">
          <AudioLines :class="{ talking: phase === 'speaking' }" />
          <span>{{ host.name }}</span>
          <span class="host-role">AI 面试官</span>
        </div>
        <span class="call-progress">{{ progress }}</span>
      </div>
      <div class="stage-lower">
        <div class="meeting-message">
          <div v-if="cameraError" role="alert" class="call-notice">
            {{ cameraError }}
            <button aria-label="关闭摄像头提示" @click="cameraError = ''"><X /></button>
          </div>
          <div v-if="problem" role="alert" class="call-notice">
            {{ problem }}
            <button aria-label="关闭语音提示" @click="problem = ''"><X /></button>
          </div>
          <p v-if="lost && !answer && !waiting && !recording" class="call-notice">
            上次中断时这轮尚未提交，请重新作答。
          </p>
          <div v-if="waiting" class="call-notice" role="status">
            <span v-if="busy">面试官正在整理你的回答…</span>
            <button v-else-if="screen.recoverable" @click="emit('send', 'RECOVER')">
              <RefreshCw />
              使用备用流程继续
            </button>
            <button v-else @click="emit('sync')">
              <RefreshCw />
              刷新进度
            </button>
          </div>
          <template v-else>
            <small class="preset-notice" v-if="screen.preset">本轮采用预设追问</small>
            <div class="subtitles" v-if="captions">
              <h2 class="room-question" :key="screen.roundId" ref="prompt" aria-live="polite">
                {{ screen.prompt }}
              </h2>
              <button
                v-if="clipped"
                title="展开完整问题"
                aria-label="展开完整问题"
                @click="details?.showModal()"
              >
                <Maximize />
              </button>
            </div>
          </template>
        </div>
        <aside class="self-view" v-show="camera === 'on'" aria-label="本机摄像头预览">
          <video ref="video" muted playsinline autoplay></video>
          <span>仅自己可见</span>
          <button aria-label="关闭预览" title="关闭预览" @click="closeCamera"><X /></button>
        </aside>
      </div>
    </div>
    <div class="meeting-compose" v-if="editing">
      <div class="draft">
        <label for="answer" v-if="wasVoice">核对转写，可直接修改术语</label>
        <textarea
          v-model="answer"
          id="answer"
          ref="editor"
          :aria-label="wasVoice ? '核对转写，可直接修改术语' : '文字回答'"
          maxlength="4000"
          rows="2"
          placeholder="输入你的回答…"
          @keydown.ctrl.enter.prevent="submit"
          @keydown.meta.enter.prevent="submit"
        ></textarea>
        <small :class="{ error: answer.length > 4000 }">{{ answer.length }} / 4000</small>
      </div>
      <button class="primary" @click="submit" :disabled="!canSend">
        <Send />
        确认提交
      </button>
    </div>
    <footer class="meeting-footer">
      <div class="call-status" role="status" :class="{ active: recording }">
        <div v-if="recording" class="meter">
          <i v-for="n of 7" :key="n" :style="{ height: 3 + (n % 2 ? 12 : 22) * level + 'px' }"></i>
        </div>
        <i v-else></i>
        {{ status }}
      </div>
      <div class="call-dock" role="group" aria-label="通话控制">
        <button
          v-if="voice"
          class="call-action mic-action"
          :class="{ recording }"
          :disabled="waiting"
          @click="pending ? stop() : emit('listen')"
        >
          <span>
            <Square v-if="recording" fill="currentColor" />
            <X v-else-if="pending" />
            <Mic v-else />
          </span>
          {{ micLabel }}
        </button>
        <button
          class="call-action"
          :aria-label="cameraLabel"
          :aria-pressed="camera === 'on'"
          title="摄像头仅供本机预览，不录制、不上传"
          @click="toggleCamera"
        >
          <span>
            <Video v-if="camera === 'on'" />
            <X v-else-if="camera === 'pending'" />
            <VideoOff v-else />
          </span>
          {{ camera === 'pending' ? '取消开启' : '摄像头' }}
        </button>
        <template v-if="voice">
          <button
            class="call-action"
            :aria-label="captions ? '关闭字幕' : '开启字幕'"
            :aria-pressed="captions"
            @click="captions = !captions"
          >
            <span>
              <Captions v-if="captions" />
              <CaptionsOff v-else />
            </span>
            字幕
          </button>
          <button class="call-action" :disabled="waiting || recording || pending" @click="repeat">
            <span>
              <CircleStop v-if="playing" />
              <RotateCcw v-else />
            </span>
            {{ playing ? '停止播报' : '请求复述' }}
          </button>
        </template>
        <template v-else>
          <button class="call-action" :disabled="waiting" @click="details?.showModal()">
            <span><FileText /></span>
            查看问题
          </button>
          <button class="call-action" :disabled="waiting" @click="emit('send', 'SKIP')">
            <span><SkipForward /></span>
            跳过本轮
          </button>
        </template>
        <button class="call-action end-action" :disabled="waiting" @click="requestEnd">
          <span><PhoneOff /></span>
          结束面试
        </button>
      </div>
      <div class="side-control">
        <button v-if="recording" @click="stop">取消录音</button>
        <button v-else-if="voice && !typed && !pending && !waiting" @click="compose">
          <Keyboard />
          文字作答
        </button>
        <button v-else-if="voice && editing" @click="typed = false">
          <ChevronDown />
          收起文字
        </button>
      </div>
    </footer>
    <dialog class="surface" ref="details" aria-label="完整问题">
      <form method="dialog" class="stack">
        <div class="between">
          <h3>完整问题</h3>
          <button class="icon" aria-label="关闭问题"><X /></button>
        </div>
        <p class="full-question">{{ screen.prompt }}</p>
        <button class="secondary">返回面试</button>
      </form>
    </dialog>
    <dialog class="surface" ref="endDialog" aria-label="提前结束面试">
      <form method="dialog" class="stack">
        <h3>提前结束本场面试？</h3>
        <p class="muted">已提交的回答会进入报告，未确认的录音和文字会丢失。</p>
        <div class="row">
          <button class="secondary" autofocus>继续面试</button>
          <button class="danger" @click="end">确认结束</button>
        </div>
      </form>
    </dialog>
  </section>
</template>
