<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowRight,
  AudioLines,
  Mic,
  Play,
  Square,
  Volume2,
  CheckCircle2,
  FileText,
  ClipboardList,
  Lightbulb,
  MessagesSquare,
  ChevronLeft
} from '@lucide/vue'
import { api } from '../api'
import { useApp } from '../store'
import { useAudio } from '../audio'
import JobPlan from '../components/JobPlan.vue'
import InterviewHost from '../meeting/InterviewHost.vue'
import {
  kinds,
  outlines,
  suggestedCount,
  interviewName,
  type Focus,
  type QuestionMode,
  type Kind,
  autoVoiceKey,
  type Card,
  type Screen,
  type Profile,
  type Services
} from '../interviews'

const app = useApp()
const router = useRouter()
const query = useRoute().query
const { phase, level, problem, playback, speak, record, finish, stop } = useAudio()
const direction = app.interviewDirections.find((d) => d === query.direction) || app.direction
const kind: Kind =
  typeof query.kind === 'string' && Object.hasOwn(kinds, query.kind) ? (query.kind as Kind) : 'TECH'
const isTech = kind === 'TECH'
const steps = kind === 'TECH' ? [] : outlines[kind]
const guided = ref(query.mode === 'guide' || (!isTech && query.mode !== 'mock'))
const job = ref(isTech && query.plan === 'job')
const selection = ref<QuestionMode>(query.questionMode === 'BANK' ? 'BANK' : 'AI')
const questionMode = computed<QuestionMode>(() => (guided.value ? 'BANK' : selection.value))
const dynamic = computed(() => isTech && questionMode.value === 'AI')
const jobDescription = ref('')
const targets = ref<Focus[]>([])
const matching = ref(false)
const form = reactive({
  direction,
  difficulty: '综合',
  count: suggestedCount(direction),
  followLimit: 1,
  project: '',
  topicIds: [] as number[]
})
const active = ref<Card>()
const profile = ref<Profile>()
const services = ref<Services>()
const useProject = ref(false)
const hasProject = computed(() => kind === 'PROJECT' || (isTech && useProject.value))
const voice = ref(sessionStorage.getItem(autoVoiceKey) !== 'off')
const busy = ref(false)
const check = ref('')
const expand = ref(false)
const trackFocuses = computed(
  () => app.interviewTracks.find((t) => t.direction === form.direction)?.focuses || []
)
const topics = computed(() =>
  dynamic.value
    ? [...new Map(trackFocuses.value.map((f) => [f.topicId, { id: f.topicId, name: f.topic }])).values()]
    : app.topics.filter((t) => t.directions.split(',').includes(form.direction))
)
const available = computed(() => {
  if (dynamic.value)
    return new Set(
      trackFocuses.value
        .filter(
          (f) =>
            (!form.topicIds.length || form.topicIds.includes(f.topicId)) &&
            (form.difficulty === '综合' || form.difficulty === f.difficulty)
        )
        .map((f) => f.topicId + '/' + f.concept)
    ).size
  return app.questions.filter(
    (q) =>
      topics.value.some((t) => t.id === q.topicId) &&
      (!form.topicIds.length || form.topicIds.includes(q.topicId)) &&
      (form.difficulty === '综合' || form.difficulty === q.difficulty)
  ).length
})
const total = computed(() => (!isTech ? 1 : job.value ? targets.value.length : form.count))
const valid = computed(
  () =>
    services.value &&
    !!form.direction &&
    !matching.value &&
    total.value >= 1 &&
    total.value <= 10 &&
    (!isTech || total.value <= available.value) &&
    (!useProject.value || !!form.project.trim())
)
watch(
  () => form.direction,
  (d, before) => {
    if (before !== undefined) {
      app.chooseDirection(d)
      void router.replace({ query: { ...query, direction: d } })
    }
    form.topicIds = []
    if (dynamic.value) jobDescription.value = ''
    form.count = Math.min(suggestedCount(d), available.value || 1)
  },
  { immediate: true }
)
watch(questionMode, () => {
  form.topicIds = []
  targets.value = []
  jobDescription.value = ''
  matching.value = false
  form.count = Math.min(suggestedCount(form.direction), available.value || 1)
})
watch(job, () => {
  form.topicIds = []
  targets.value = []
  matching.value = false
  jobDescription.value = ''
})
watch([voice, guided], () => {
  stop()
  problem.value = ''
})
function previewVoice() {
  if (phase.value !== 'idle') return stop()
  void speak('你好，我是你的面试官。现在可以听清我的声音吗？')
}
onMounted(async () => {
  const [past, p, s] = await Promise.all([
    api<Card[]>('/interviews'),
    api<Profile>('/profile'),
    api<Services>('/services')
  ])
  profile.value = p
  active.value = past.find((r) => !r.finishedAt)
  services.value = s
  if (!s.speech) voice.value = false
})
async function launch() {
  if (!valid.value || busy.value) return
  stop()
  busy.value = true
  try {
    const general = {
      direction: form.direction,
      guided: guided.value,
      followLimit: form.followLimit,
      project: hasProject.value ? form.project.trim() : ''
    }
    const screen = isTech
      ? await api<Screen>('/interviews', 'POST', {
          ...general,
          difficulty: form.difficulty,
          count: total.value,
          topicIds: form.topicIds,
          targets: job.value ? targets.value : undefined,
          questionMode: questionMode.value,
          jobDescription: dynamic.value && job.value ? jobDescription.value.trim() : ''
        })
      : await api<Screen>('/interviews/coaching', 'POST', { ...general, kind })
    sessionStorage.setItem(autoVoiceKey, voice.value ? 'on' : 'off')
    await router.push('/interview/' + screen.session.id)
  } finally {
    busy.value = false
  }
}
async function testMic() {
  if (phase.value === 'recording') {
    check.value = await finish(true)
    return
  }
  check.value = ''
  await record(() => void testMic(), 8)
}
</script>
<template>
  <section class="page stack">
    <RouterLink to="/" class="more">
      <ChevronLeft :size="16" />
      返回首页
    </RouterLink>
    <div class="between wrap">
      <h1>{{ isTech ? '面试准备' : kinds[kind] + '陪练' }}</h1>
      <RouterLink to="/reports" class="link">
        历史面试
        <ArrowRight />
      </RouterLink>
    </div>
    <div v-if="active" class="notice between wrap">
      <span>
        上次的{{ interviewName(active) }}还未结束，已答 {{ active.answered }} / {{ active.count }} 道主问题。
      </span>
      <RouterLink :to="'/interview/' + active.id" class="link">
        继续面试
        <ArrowRight />
      </RouterLink>
    </div>
    <div class="prepare-layout">
      <form class="surface stack" @submit.prevent="launch">
        <div class="stack-sm">
          <div class="between wrap">
            <h3>训练方式</h3>
            <span class="tag">{{ isTech ? '技术题计分' : '表达训练 · 不计技术分' }}</span>
          </div>
          <div class="segmented" role="group" aria-label="训练方式">
            <button
              type="button"
              @click="guided = false"
              :aria-pressed="!guided"
              :class="{ active: !guided }"
            >
              <MessagesSquare />
              {{ isTech ? '模拟模式' : '直接模拟' }}
            </button>
            <button type="button" @click="guided = true" :aria-pressed="guided" :class="{ active: guided }">
              <Lightbulb />
              {{ isTech ? '辅导模式' : '先看提纲' }}
            </button>
          </div>
          <p class="small muted" v-if="isTech">
            {{
              guided
                ? '直接开始练题。可以请求提示，每题追问结束后查看反馈并重答。'
                : '进入视频面试室，从自我介绍开始。面试中不显示提示，结束后自动打开评估报告。'
            }}
          </p>
          <template v-else>
            <div v-if="guided" class="wrap">
              <span class="tag" v-for="(point, i) in steps" :key="point">{{ i + 1 }}　{{ point }}</span>
            </div>
            <p class="small muted">
              {{
                guided ? '先按提纲组织表达。' : '进入视频面试室直接回答，不展示提纲。'
              }}面试官根据你的回答决定是否追问，结束后单独点评。
            </p>
          </template>
        </div>
        <div v-if="isTech && !guided" class="stack-sm">
          <h3>题目来源</h3>
          <div class="segmented" role="group" aria-label="题目来源">
            <button
              type="button"
              :aria-pressed="selection === 'AI'"
              :class="{ active: selection === 'AI' }"
              @click="selection = 'AI'"
            >
              AI 动态出题
            </button>
            <button
              type="button"
              :aria-pressed="selection === 'BANK'"
              :class="{ active: selection === 'BANK' }"
              @click="selection = 'BANK'"
            >
              题库抽题
            </button>
          </div>
          <p class="small muted" v-if="dynamic">
            按考点和难度生成本场题目，作答前固定题目与评分要点，刷新后保持一致。生成不成功时使用备用题，报告会注明来源。
          </p>
          <p class="small muted" v-else>从已发布题库中抽题，可在报告中继续练习相同考点。</p>
        </div>
        <div class="divider"></div>
        <div class="fields">
          <label>
            求职方向
            <select v-model="form.direction">
              <option v-for="d in app.interviewDirections" :key="d">{{ d }}</option>
            </select>
          </label>
          <label v-if="isTech">
            面试难度
            <select v-model="form.difficulty">
              <option>综合</option>
              <option>基础</option>
              <option>进阶</option>
              <option>挑战</option>
            </select>
          </label>
          <label v-if="isTech && !job">
            主问题数量
            <select v-model="form.count">
              <option v-for="n in 10" :key="n" :value="n" :disabled="n > available">{{ n }} 道</option>
            </select>
          </label>
          <label>
            每题追问上限
            <select v-model="form.followLimit">
              <option :value="0">不追问</option>
              <option :value="1">1 次</option>
              <option :value="2">2 次</option>
            </select>
          </label>
        </div>
        <div v-if="isTech" class="stack-sm">
          <div class="between wrap">
            <h3>选题方式</h3>
            <span class="tag">可用 {{ available }} {{ dynamic ? '个考点' : '题' }}</span>
          </div>
          <div class="segmented" role="group" aria-label="选题方式">
            <button type="button" :aria-pressed="!job" :class="{ active: !job }" @click="job = false">
              {{ dynamic ? '按考点出题' : '按分类抽题' }}
            </button>
            <button type="button" :aria-pressed="job" :class="{ active: job }" @click="job = true">
              <ClipboardList />
              按岗位组卷
            </button>
          </div>
        </div>
        <JobPlan
          v-if="job"
          v-model="targets"
          v-model:pending="matching"
          v-model:description="jobDescription"
          :question-mode="questionMode"
          :direction="form.direction"
          :difficulty="form.difficulty"
          :llm="!!services?.llm"
        />
        <div v-else-if="isTech">
          <button class="link" type="button" @click="expand = !expand" :aria-expanded="expand">
            {{ expand ? '收起分类' : '限定知识分类' }} ·
            {{ form.topicIds.length ? form.topicIds.length + ' 个分类' : '全部分类' }}
          </button>
          <div v-if="expand" class="wrap check-list">
            <label class="row" v-for="t in topics" :key="t.id">
              <input type="checkbox" :value="t.id" v-model="form.topicIds" />
              {{ t.name }}
            </label>
          </div>
        </div>
        <p v-if="isTech && !job && available < form.count" class="warning small">
          所选范围只有 {{ available }} {{ dynamic ? '个可用考点' : '道可用题' }}，请调整题量或范围。
          <button v-if="available" type="button" class="link" @click="form.count = available">
            改为 {{ available }} 题
          </button>
        </p>
        <div class="divider"></div>
        <div class="between wrap" v-if="kind === 'PROJECT' || isTech">
          <h3 v-if="kind === 'PROJECT'">项目背景（可选）</h3>
          <label class="row" v-else>
            <input type="checkbox" v-model="useProject" />
            加入项目经历提问
          </label>
          <RouterLink to="/profile" class="more">
            <FileText :size="16" />
            简历与项目
          </RouterLink>
        </div>
        <template v-if="hasProject">
          <button v-if="profile?.content" class="link" type="button" @click="form.project = profile.content">
            载入「{{ profile.title }}」
          </button>
          <textarea
            v-model="form.project"
            aria-label="项目背景"
            placeholder="描述项目目标、技术栈和自己的职责，请先删除姓名、电话等个人信息。"
            rows="4"
            maxlength="4000"
          ></textarea>
          <small class="muted">
            {{
              isTech ? '项目提问不计入技术分数。' : '可以不填，开始后直接口述项目。'
            }}填写的内容将作为本场快照保存。
          </small>
          <p v-if="isTech" class="small muted">
            {{
              form.followLimit
                ? '面试官会根据你的项目回答继续追问，最多 ' +
                  form.followLimit +
                  ' 次；回答充分时直接进入技术题。'
                : '项目回答后直接进入技术题，本场不追加追问。'
            }}
          </p>
        </template>
        <p v-if="services && !services.llm" class="warning small">
          {{
            dynamic ? '文本模型尚未配置，本场将使用备用题。' : '文本模型尚未配置。'
          }}已提交的回答会保留，接入后可在报告中重试评价。{{
            isTech && useProject ? '项目回答后会直接进入技术题。' : ''
          }}
        </p>
        <div class="between wrap small">
          <span v-if="job && !total" class="muted">请先匹配或手选至少一个考点</span>
          <span v-else-if="isTech">
            本场 {{ total }} 道主问题{{ useProject ? ' ＋ 1 道项目题' : ''
            }}{{
              total ? ' · 约 ' + (total * 3 + (useProject ? 2 + form.followLimit * 2 : 0)) + ' 分钟' : ''
            }}
          </span>
          <span v-else>1 道主问题 · 约 {{ form.followLimit * 2 + 1 }} 分钟</span>
          <span class="muted">
            {{ form.followLimit ? '每题最多追问 ' + form.followLimit + ' 次' : '不追问' }}
          </span>
        </div>
        <button class="primary" :disabled="!valid || busy || phase !== 'idle'">
          <Play :size="18" />
          {{
            busy
              ? dynamic
                ? '正在生成本场题目…'
                : '正在准备面试…'
              : (voice ? '开始语音' : '开始文字') + (isTech ? '面试' : '陪练')
          }}
        </button>
        <small class="muted">
          开始即确认本场设置。第三方模型将处理题目、已确认的作答文本及所选项目经历，用于提问与点评。录音仅用于千问转写，系统不保存音频。
        </small>
      </form>
      <aside class="surface stack device">
        <div class="between">
          <h3>设备检查</h3>
          <span class="tag" :class="{ green: voice }">{{ voice ? '语音模式' : '文字模式' }}</span>
        </div>
        <div v-if="!guided" class="host-preview" role="img" aria-label="面试官预览">
          <InterviewHost :phase="phase" :playback="playback" />
        </div>
        <img class="device-orb" v-else-if="app.sky" src="../assets/sky-mentor.svg" alt="" />
        <img class="device-orb" v-else src="../assets/aurora.svg" alt="" />
        <div class="segmented">
          <button @click="voice = true" :disabled="!services?.speech" :class="{ active: voice }">
            <AudioLines />
            语音
          </button>
          <button @click="voice = false" :class="{ active: !voice }">纯文字</button>
        </div>
        <small v-if="!guided" class="muted">
          摄像头默认关闭，可在面试中开启本机预览。画面不会录制或上传。
        </small>
        <template v-if="voice">
          <button
            class="secondary"
            :disabled="!['idle', 'speaking', 'loading'].includes(phase)"
            @click="previewVoice"
          >
            <Volume2 />
            {{ phase === 'loading' ? '取消加载' : phase === 'speaking' ? '停止播放' : '试播面试官声音' }}
          </button>
          <small class="muted">点击测试后浏览器会请求麦克风权限。测试只在本机检查音量，不上传录音。</small>
          <button class="secondary" :disabled="!['idle', 'recording'].includes(phase)" @click="testMic">
            <Square v-if="phase === 'recording'" />
            <Mic v-else />
            {{ phase === 'recording' ? '结束测试' : '测试麦克风' }}
          </button>
          <div class="bar" v-if="phase === 'recording'">
            <div :style="{ width: level * 100 + '%' }"></div>
          </div>
          <span v-if="check" class="row done">
            <CheckCircle2 :size="18" />
            {{ check }}
          </span>
          <small v-if="problem" class="error" role="alert">{{ problem }}</small>
        </template>
        <p v-else class="muted">
          {{
            services && !services.speech ? '当前未配置语音服务。' : ''
          }}可以直接阅读面试题并输入回答，面试流程和评分规则相同。
        </p>
      </aside>
    </div>
  </section>
</template>

<style scoped>
.host-preview {
  position: relative;
  height: clamp(182px, 23vh, 242px);
  overflow: clip;
  border-radius: 15px;
  background: #978b82 center 40% / cover url('../meeting/office.jpg');
}
</style>
