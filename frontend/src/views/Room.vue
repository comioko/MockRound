<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import {
  ArrowRight,
  CircleStop,
  Keyboard,
  Mic,
  RotateCcw,
  Send,
  SkipForward,
  Volume2,
  VolumeX,
  X,
  RefreshCw,
  History
} from '@lucide/vue'
import { api, notifyError } from '../api'
import GuidedFeedback from '../components/GuidedFeedback.vue'
import MeetingRoom from '../meeting/MeetingRoom.vue'
import { hostKey, interviewerFor } from '../meeting/interviewers'
import { autoVoiceKey, interviewName, type Screen } from '../interviews'
import { useAudio } from '../audio'
import interviewer from '../assets/interviewer.svg?raw'

const router = useRouter()
const id = Number(useRoute().params.id)
const host = interviewerFor(id)
const screen = ref<Screen>()
const lost = ref(false)
const showHint = ref(false)
const coach = computed(() => !!screen.value?.session.kind && screen.value.session.kind !== 'TECH')
const marker = 'mockround.unsent.' + id
const hintMarker = 'mockround.hint.' + id
function revealHint() {
  if (!screen.value?.hint) return
  showHint.value = true
  sessionStorage.setItem(hintMarker, screen.value.roundId)
}
const answer = ref('')
const voice = ref(sessionStorage.getItem(autoVoiceKey) !== 'off')
const typed = ref(!voice.value)
const wasVoice = ref(false)
const busy = ref(false)
const history = ref(false)
const endDialog = ref<HTMLDialogElement>()
const audio = useAudio()
const { phase, problem, seconds, level, speak, stop, record, finish } = audio
const playing = computed(() => ['speaking', 'loading'].includes(phase.value))
const finished = computed(() => screen.value?.session.stage === 'FINISHED')
const waiting = computed(() => busy.value || screen.value?.session.stage === 'GRADING')
const state = computed(() => (waiting.value ? 'thinking' : phase.value))
const title = computed(() => {
  const x = screen.value
  if (!x) return ''
  switch (x.session.stage) {
    case 'COACH':
      return x.topic + (x.followNumber ? ' · 追问 ' + x.followNumber : '')
    case 'FEEDBACK':
      return x.topic + ' · 反馈'
    case 'GRADING':
      return '已保存本轮回答'
    case 'INTRO':
      return '自我介绍'
    case 'PROJECT':
      return '项目经历'
    case 'FINISHED':
      return coach.value ? '陪练结束' : '面试结束'
    default:
      return x.topic + (x.followNumber ? ' · 追问 ' + x.followNumber : '')
  }
})
const labels = {
  idle: '等待回答',
  speaking: '面试官正在提问',
  permission: '等待麦克风授权',
  loading: '准备播报',
  recording: '正在倾听',
  transcribing: '正在转写',
  thinking: '正在思考'
}
const caption = computed(() => (finished.value ? '本场已完成' : labels[state.value]))
let timer: number | undefined
let disposed = false
const unconfirmed = computed(
  () => !!answer.value.trim() || phase.value === 'recording' || phase.value === 'transcribing'
)
watch(unconfirmed, (pending) => {
  if (pending && screen.value) sessionStorage.setItem(marker, screen.value.roundId)
  else sessionStorage.removeItem(marker)
})
function alertBeforeExit(event: BeforeUnloadEvent) {
  if (unconfirmed.value) {
    event.preventDefault()
    event.returnValue = true
  }
}
onBeforeRouteLeave(
  (to) =>
    to.path === '/login' || !unconfirmed.value || window.confirm('尚未提交的内容会丢失，确认离开本轮面试吗？')
)
async function sync() {
  const next = await api<Screen>('/interviews/' + id)
  if (disposed) return
  update(next)
}
function update(next: Screen) {
  lost.value = !screen.value && sessionStorage.getItem(marker) === next.roundId
  if (!screen.value) sessionStorage.removeItem(marker)
  const changed = next.roundId !== screen.value?.roundId
  screen.value = next
  if (changed) {
    showHint.value = !!next.hint && sessionStorage.getItem(hintMarker) === next.roundId
    if (!showHint.value) sessionStorage.removeItem(hintMarker)
  }
  clearTimeout(timer)
  if (!next.session.guided && finished.value) {
    stop()
    answer.value = ''
    sessionStorage.removeItem(marker)
    sessionStorage.removeItem(hostKey + '.' + id)
    void router.replace('/reports/' + id)
    return
  }
  if (next.session.stage === 'GRADING') {
    if (!next.recoverable) timer = window.setTimeout(() => void sync().catch(notifyError), 2400)
    return
  }
  if (changed) {
    window.scrollTo({ top: 0 })
    answer.value = ''
    wasVoice.value = false
    problem.value = ''
    typed.value = !voice.value
    if (voice.value && !next.feedback && !finished.value)
      void speak(next.prompt, next.session.guided ? undefined : host.id)
  }
}
async function send(action: 'ANSWER' | 'SKIP' | 'END' | 'RECOVER' | 'NEXT' | 'REPEAT') {
  if (!screen.value || busy.value) return
  if (action === 'SKIP' && unconfirmed.value && !window.confirm('尚有未提交的回答，确定跳过这一轮吗？'))
    return
  stop()
  busy.value = true
  try {
    const next = await api<Screen>('/interviews/' + id + '/answer', 'POST', {
      roundId: screen.value.roundId,
      action,
      text: action === 'ANSWER' ? answer.value : '',
      usedHint: showHint.value,
      inputMode: wasVoice.value ? 'VOICE' : 'TEXT'
    })
    if (!disposed) update(next)
  } finally {
    busy.value = false
  }
}
async function listen() {
  if (phase.value === 'recording') {
    const result = await finish()
    if (result) {
      answer.value = result
      wasVoice.value = true
      typed.value = true
    }
    return
  }
  lost.value = false
  await record(() => void listen())
}
function toggleVoice() {
  stop()
  voice.value = !voice.value
  sessionStorage.setItem(autoVoiceKey, voice.value ? 'on' : 'off')
  typed.value = !voice.value || !!answer.value
}
function leave() {
  void router.push('/reports')
}
onMounted(() => {
  window.addEventListener('beforeunload', alertBeforeExit)
  return sync()
})
onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', alertBeforeExit)
  disposed = true
  clearTimeout(timer)
})
</script>

<template>
  <template v-if="screen && !screen.session.guided">
    <div v-if="finished" class="empty">
      正在打开评估报告…
      <RouterLink :to="'/reports/' + id" class="link">查看报告</RouterLink>
    </div>
    <MeetingRoom
      v-else
      :screen="screen"
      :audio="audio"
      :host="host"
      :voice="voice"
      :busy="busy"
      :lost="lost"
      :was-voice="wasVoice"
      v-model:answer="answer"
      v-model:typed="typed"
      @listen="listen"
      @toggle-voice="toggleVoice"
      @send="send"
      @sync="sync"
      @leave="leave"
    />
  </template>
  <div v-else-if="screen" class="room">
    <header class="room-bar">
      <div class="logo">
        <img src="/mark.svg" alt="" />
        MockRound
      </div>
      <span class="muted">
        {{ interviewName(screen.session) }}{{ screen.session.tailored ? ' · 岗位组卷' : '' }}
      </span>
      <div class="row ml">
        <button class="icon" @click="history = !history" aria-label="查看已确认的问答"><History /></button>
        <button
          class="icon"
          v-if="!finished"
          @click="toggleVoice"
          :disabled="phase === 'recording' || phase === 'transcribing'"
          :aria-label="voice ? '关闭自动播报' : '开启自动播报'"
        >
          <Volume2 v-if="voice" />
          <VolumeX v-else />
        </button>
        <button class="secondary" @click="leave" :disabled="busy || phase === 'recording'">
          {{ finished ? '返回记录' : '暂时离开' }}
        </button>
      </div>
    </header>
    <section class="room-core">
      <div class="between phase-bar">
        <span>{{ title }}</span>
        <span v-if="coach" class="muted">
          {{ screen.session.direction }} · {{ screen.session.guided ? '提纲辅导' : '直接模拟' }}
        </span>
        <span v-else class="muted">
          主问题
          {{
            finished
              ? screen.session.answered
              : screen.session.stage === 'INTRO' || screen.session.stage === 'PROJECT'
                ? 0
                : screen.position
          }}
          / {{ screen.session.count }}
        </span>
      </div>
      <div class="bar">
        <div
          :style="{
            width:
              (finished
                ? 100
                : coach
                  ? Math.min(100, (screen.transcript.length * 100) / (1 + screen.session.followLimit))
                  : (Math.max(0, screen.position - (screen.feedback ? 0 : 1)) / screen.session.count) * 100) +
              '%'
          }"
        ></div>
      </div>
      <template v-if="screen.feedback">
        <GuidedFeedback
          :entry="screen.feedback"
          :busy="busy"
          :last="screen.position === screen.session.count"
          @send="send"
        />
        <button class="more" :disabled="busy" @click="endDialog?.showModal()">提前结束</button>
      </template>
      <template v-else>
        <div class="host" :class="state">
          <div class="portrait" v-html="interviewer"></div>
          <div class="speaking-strip">
            <i v-for="n in 11" :key="n" :style="{ animationDelay: n * 0.09 + 's' }"></i>
          </div>
        </div>
        <div class="host-status">
          <i></i>
          {{ caption }}
        </div>
        <h2 aria-live="polite" class="room-question">
          {{ waiting ? '回答已提交，正在分析本轮内容…' : screen.prompt }}
        </h2>
        <p v-if="screen.awaitingRepeat && !waiting" class="small muted preset-hint">
          本次重答尚未提交，跳过或结束会保留上一份回答。
        </p>
        <p v-if="screen.preset && !waiting && !finished" class="small muted preset-hint">本轮采用预设追问</p>
        <div class="room-hint stack-sm" v-if="screen.hint && !waiting">
          <button class="link" v-if="!coach" @click="revealHint" :disabled="showHint">
            {{ showHint ? '已查看提示' : '给我提示' }}
          </button>
          <p v-if="coach || showHint" class="notice">
            <b class="accent">{{ coach ? '回答提纲' : '思路提示' }}　</b>
            {{ screen.hint }}
          </p>
        </div>
        <p v-if="lost" class="warning small">上次中断时这轮尚未提交，录音和草稿没有保存，请重新作答。</p>
        <div v-if="problem" class="warning small" role="alert">{{ problem }}</div>
        <div v-if="finished" class="answer-controls">
          <RouterLink :to="'/reports/' + id" class="primary">
            {{ coach ? '查看陪练点评' : '查看面试报告' }}
            <ArrowRight />
          </RouterLink>
        </div>
        <template v-else-if="waiting">
          <div class="answer-controls">
            <button class="secondary" v-if="screen.recoverable" @click="send('RECOVER')">
              <RefreshCw />
              使用备用流程继续
            </button>
            <button v-else-if="!busy" class="link" @click="sync">
              <RefreshCw />
              刷新进度
            </button>
            <span class="muted" v-else>请稍候，面试官正在准备下一步。</span>
          </div>
        </template>
        <template v-else>
          <div class="answer-controls" v-if="playing">
            <button class="secondary" @click="stop">
              <CircleStop />
              {{ phase === 'loading' ? '取消播报' : '停止播报，立即作答' }}
            </button>
          </div>
          <div class="answer-controls" v-else-if="phase === 'recording'">
            <div class="level">
              <span :style="{ height: Math.max(5, level * 32) + 'px' }" v-for="i in 8" :key="i"></span>
            </div>
            <button class="primary" @click="listen">
              <CircleStop />
              结束回答 · {{ seconds }}s
            </button>
            <button class="link" @click="stop">取消录音</button>
          </div>
          <div class="answer-controls" v-else-if="phase !== 'idle'">
            <span>{{ caption }}…</span>
            <button class="link" @click="stop">取消</button>
          </div>
          <div class="stack-sm answer-entry" v-else>
            <template v-if="typed">
              <div class="between">
                <label for="answer">{{ wasVoice ? '核对转写，可直接修改术语' : '文字回答' }}</label>
                <small class="muted">{{ answer.length }} / 4000</small>
              </div>
              <textarea
                v-model="answer"
                id="answer"
                rows="4"
                maxlength="4000"
                placeholder="在这里输入回答，确认后再提交…"
                @keydown.ctrl.enter="answer.trim() && send('ANSWER')"
              ></textarea>
            </template>
            <div class="answer-controls">
              <button class="secondary" v-if="voice" @click="speak(screen.prompt)">
                <RotateCcw />
                重听
              </button>
              <button v-if="voice" :class="typed ? 'secondary' : 'primary mic-button'" @click="listen">
                <Mic />
                {{ typed ? '重新录音' : '开始回答' }}
              </button>
              <button v-if="!typed" class="secondary" @click="typed = true">
                <Keyboard />
                文字作答
              </button>
              <button
                v-else
                class="primary"
                @click="send('ANSWER')"
                :disabled="!answer.trim() || answer.length > 4000"
              >
                <Send />
                确认提交
              </button>
            </div>
            <small class="muted" v-if="!typed">每次最长录音 3 分钟，转写后可修改和重录</small>
          </div>
          <div class="room-footer" v-if="!finished">
            <button class="more" :disabled="phase !== 'idle'" @click="send('SKIP')">
              <SkipForward :size="16" />
              {{ screen.awaitingRepeat ? '保留上次回答' : '跳过本轮' }}
            </button>
            <button class="more" :disabled="phase !== 'idle'" @click="endDialog?.showModal()">
              提前结束
            </button>
          </div>
        </template>
      </template>
    </section>
    <aside v-if="history" class="transcript surface stack">
      <div class="between">
        <h3>已确认的问答</h3>
        <button class="icon" aria-label="关闭问答" @click="history = false"><X /></button>
      </div>
      <p v-if="!screen.transcript.length" class="muted">尚未提交回答。</p>
      <div class="stack-sm" v-for="a in screen.transcript" :key="a.roundId">
        <p>{{ a.question }}</p>
        <pre class="notice">{{ a.skipped ? '已跳过' : a.text }}</pre>
      </div>
    </aside>
    <dialog ref="endDialog" class="surface">
      <form method="dialog" class="stack">
        <h3>提前结束本场面试？</h3>
        <p class="muted">已提交的回答会进入报告，未确认的录音和文字会丢失。</p>
        <div class="row">
          <button class="secondary">继续面试</button>
          <button class="danger" @click="send('END')">确认结束</button>
        </div>
      </form>
    </dialog>
  </div>
  <div v-else class="empty">
    正在恢复面试…
    <button class="link" @click="sync">重新连接</button>
    <RouterLink class="link" to="/reports">返回记录</RouterLink>
  </div>
</template>
