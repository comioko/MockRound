<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  ArrowRight,
  AudioLines,
  Mic,
  Play,
  Square,
  Volume2,
  CheckCircle2,
  FileText,
  ChevronLeft
} from '@lucide/vue'
import { api } from '../api'
import { useApp } from '../store'
import { useAudio } from '../audio'
import { autoVoiceKey, type Card, type Screen, type Profile, type Services } from '../interviews'

const app = useApp()
const router = useRouter()
const { phase, level, problem, speak, record, finish, stop } = useAudio()
const form = reactive({
  direction: app.directions[0] || '',
  difficulty: '综合',
  count: 5,
  followLimit: 1,
  project: '',
  topicIds: [] as number[]
})
const active = ref<Card>()
const profile = ref<Profile>()
const services = ref<Services>()
const useProject = ref(false)
const voice = ref(sessionStorage.getItem(autoVoiceKey) !== 'off')
const busy = ref(false)
const check = ref('')
const expand = ref(false)
const topics = computed(() => app.topics.filter((t) => t.directions.split(',').includes(form.direction)))
const available = computed(
  () =>
    app.questions.filter(
      (q) =>
        topics.value.some((t) => t.id === q.topicId) &&
        (!form.topicIds.length || form.topicIds.includes(q.topicId)) &&
        (form.difficulty === '综合' || form.difficulty === q.difficulty)
    ).length
)
const valid = computed(
  () =>
    form.count >= 1 &&
    form.count <= available.value &&
    form.count <= 10 &&
    (!useProject.value || !!form.project.trim())
)
watch(
  () => form.direction,
  () => (form.topicIds = [])
)
watch(voice, stop)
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
    const screen = await api<Screen>('/interviews', 'POST', {
      ...form,
      project: useProject.value ? form.project : ''
    })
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
    <div class="between">
      <h1>面试准备</h1>
      <RouterLink to="/reports" class="link">
        历史面试
        <ArrowRight />
      </RouterLink>
    </div>
    <div v-if="active" class="notice between wrap">
      <span>
        你有一场未结束的{{ active.direction }}面试，已回答 {{ active.answered }} /
        {{ active.count }} 道主问题。
      </span>
      <RouterLink :to="'/interview/' + active.id" class="link">
        继续面试
        <ArrowRight />
      </RouterLink>
    </div>
    <div class="prepare-layout">
      <form class="surface stack" @submit.prevent="launch">
        <div class="between">
          <h3>选择考查范围</h3>
          <span class="tag">可用 {{ available }} 题</span>
        </div>
        <div class="fields">
          <label>
            求职方向
            <select v-model="form.direction">
              <option v-for="d in app.directions" :key="d">{{ d }}</option>
            </select>
          </label>
          <label>
            面试难度
            <select v-model="form.difficulty">
              <option>综合</option>
              <option>基础</option>
              <option>进阶</option>
              <option>挑战</option>
            </select>
          </label>
          <label>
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
        <div>
          <button class="link" type="button" @click="expand = !expand">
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
        <p class="warning small" v-if="available < form.count">
          所选范围只有 {{ available }} 道可用题。{{
            available ? '可减少题量，或调整考查范围。' : '请更换分类或难度。'
          }}
          <button v-if="available" type="button" class="link" @click="form.count = available">
            改为 {{ available }} 题
          </button>
        </p>
        <div class="divider"></div>
        <div class="between wrap">
          <label class="row">
            <input type="checkbox" v-model="useProject" />
            加入项目经历提问
          </label>
          <RouterLink to="/profile" class="more">
            <FileText :size="16" />
            简历与项目
          </RouterLink>
        </div>
        <template v-if="useProject">
          <button v-if="profile?.content" class="link" type="button" @click="form.project = profile.content">
            载入「{{ profile.title }}」
          </button>
          <textarea
            v-model="form.project"
            placeholder="描述项目目标、技术栈和自己的职责，删除姓名、电话等个人信息后再确认。"
            rows="4"
            maxlength="4000"
          ></textarea>
          <small class="muted">确认后的文字作为本场项目快照，项目提问不计入技术分数。</small>
        </template>
        <p v-if="services && !services.llm" class="warning small">
          文本模型尚未配置，已提交的回答将保留，接入后可在报告中重试评价。
        </p>
        <button class="primary" :disabled="!valid || busy || phase !== 'idle'">
          <Play :size="18" />
          {{ busy ? '正在准备面试…' : voice ? '开始语音面试' : '开始文字面试' }}
        </button>
        <small class="muted">
          开始即确认本场设置。第三方模型将处理题目、已确认的作答文本及所选项目经历，用于提问与评分。录音仅用于千问转写，系统不保存音频。
        </small>
      </form>
      <aside class="surface stack device">
        <div class="between">
          <h3>设备检查</h3>
          <span class="tag" :class="{ green: voice }">{{ voice ? '语音模式' : '文字模式' }}</span>
        </div>
        <img class="device-orb" src="../assets/aurora.svg" alt="" />
        <div class="segmented">
          <button @click="voice = true" :disabled="!services?.speech" :class="{ active: voice }">
            <AudioLines />
            语音
          </button>
          <button @click="voice = false" :class="{ active: !voice }">纯文字</button>
        </div>
        <template v-if="voice">
          <button
            class="secondary"
            :disabled="!['idle', 'speaking', 'loading'].includes(phase)"
            @click="phase === 'idle' ? speak('你好，我是你的面试官。现在可以听清我的声音吗？') : stop()"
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
