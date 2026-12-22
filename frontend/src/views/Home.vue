<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import {
  ArrowRight,
  AudioLines,
  Braces,
  Database,
  Network,
  Boxes,
  Clock3,
  ListChecks,
  ChartNoAxesColumn,
  ChevronRight,
  Mic,
  MessagesSquare,
  FolderCode,
  FileText,
  Check,
  PlayCircle,
  Lightbulb,
  FlaskConical,
  Layers,
  BookMarked
} from '@lucide/vue'
import { useApp } from '../store'
import { api } from '../api'
import { suggestedCount, interviewName, type Card } from '../interviews'
const app = useApp()
const active = ref<Card>()
const preference = 'mockround.direction'
const preferred = ref(sessionStorage.getItem(preference))
const current = computed(() => app.directions.find((d) => d === preferred.value) || app.directions[0] || '')
const shortcuts = [
  { kind: 'PROJECT', icon: FolderCode, name: '项目深挖', desc: '讲清技术选型与个人贡献' },
  { kind: 'INTRO', icon: Mic, name: '自我介绍', desc: '用一分钟展示岗位优势' },
  { kind: 'BEHAVIOR', icon: MessagesSquare, name: '综合素质', desc: '练习团队协作与情景回答' }
]
const topics = computed(() =>
  app.topics
    .filter((t) => t.directions.split(',').includes(current.value))
    .map((t) => {
      const qs = app.questions.filter((q) => q.topicId === t.id)
      const done = qs.filter((q) => app.status(q.family)?.attempts).length
      return { ...t, total: qs.length, done }
    })
    .filter((t) => t.total)
)
const featured = computed(() => topics.value.slice(0, 3))
const count = computed(() =>
  Math.min(
    suggestedCount(current.value),
    topics.value.reduce((n, t) => n + t.total, 0)
  )
)
const heading = computed(() => {
  if (!current.value) return '模拟面试'
  if (current.value === '前端开发' && topics.value.every((t) => t.name === '计算机网络'))
    return '前端网络基础'
  if (current.value === '软件测试' && topics.value.every((t) => ['软件测试', '计算机网络'].includes(t.name)))
    return '接口测试基础'
  return current.value + '面试'
})
const review = computed(() =>
  app.progress
    .filter((p) => p.review && p.originInterview)
    .map((p) => app.questions.find((q) => q.family === p.family))
    .find((q) => q && topics.value.some((t) => t.id === q.topicId))
)
const iconFor = (name: string) =>
  ({
    'Java 集合': Braces,
    'MySQL 索引': Database,
    计算机网络: Network,
    Redis: Layers,
    软件测试: FlaskConical
  })[name] || Boxes
function choose(direction: string) {
  preferred.value = direction
  sessionStorage.setItem(preference, direction)
}
function prepare(extra: Record<string, string> = {}) {
  return { path: '/interview', query: { direction: current.value, ...extra } }
}
onMounted(async () => {
  if (app.user) active.value = (await api<Card[]>('/interviews')).find((s) => !s.finishedAt)
})
</script>

<template>
  <div class="home">
    <div class="directions" role="group" aria-label="面试方向">
      <button
        v-for="d in app.directions"
        :key="d"
        type="button"
        :aria-pressed="current === d"
        @click="choose(d)"
      >
        <Check v-if="current === d" :size="15" />
        {{ d }}
      </button>
    </div>
    <section class="hero">
      <div class="orb">
        <img v-if="app.sky" src="../assets/sky-mentor.svg" fetchpriority="high" alt="" />
        <img v-else src="../assets/aurora.svg" fetchpriority="high" alt="" />
      </div>
      <div class="hero-copy">
        <div class="kicker">
          <i></i>
          AI 语音面试
        </div>
        <h1 aria-live="polite">{{ heading }}</h1>
        <div class="facts" v-if="count">
          <span>
            <ChartNoAxesColumn />
            综合难度
          </span>
          <i></i>
          <span>
            <ListChecks />
            {{ count }} 道主问题
          </span>
          <i></i>
          <span>
            <Clock3 />
            约 {{ count * 3 }} 分钟
          </span>
        </div>
        <p class="muted" v-else>
          {{ app.problem ? '请稍后重新加载题库' : '当前方向暂无在用题目，请尝试其他方向或专项陪练。' }}
        </p>
        <div v-if="count" class="hero-actions">
          <RouterLink :to="prepare()" class="primary start-interview">
            <AudioLines />
            进入面试准备
            <ArrowRight :size="18" />
          </RouterLink>
          <RouterLink :to="prepare({ plan: 'job' })" class="secondary job-cta">
            <FileText />
            按岗位组卷
          </RouterLink>
        </div>
      </div>
    </section>
    <RouterLink v-if="active" :to="'/interview/' + active.id" class="resume-session">
      <PlayCircle />
      <span class="grow">
        {{ interviewName(active) }} · 已答 {{ active.answered }} / {{ active.count }} 题
      </span>
      <b>继续上次面试</b>
      <ArrowRight :size="17" />
    </RouterLink>
    <RouterLink v-else-if="review" :to="'/practice/' + review.id" class="resume-session">
      <BookMarked />
      <span class="grow">面试复习 · {{ review.concept }}</span>
      <b>继续练习</b>
      <ArrowRight :size="17" />
    </RouterLink>
    <section class="practice-section" v-if="current">
      <div class="between wrap">
        <h2>专项陪练</h2>
        <RouterLink v-if="count" class="more" :to="prepare({ mode: 'guide' })">
          <Lightbulb :size="17" />
          技术题辅导
          <ArrowRight :size="17" />
        </RouterLink>
      </div>
      <div class="topic-tiles">
        <RouterLink
          v-for="(item, i) in shortcuts"
          :key="item.kind"
          :class="['coach-tile', 'tint-' + i]"
          :to="prepare({ kind: item.kind })"
        >
          <span class="topic-icon"><component :is="item.icon" /></span>
          <div class="grow">
            <h3>{{ item.name }}</h3>
            <p class="small muted">{{ item.desc }}</p>
          </div>
          <ChevronRight class="arrow" />
        </RouterLink>
      </div>
    </section>
    <section class="practice-section">
      <div class="between">
        <h2>知识点练习</h2>
        <RouterLink :to="{ path: '/practice', query: { direction: current } }" class="more">
          查看题库
          <ArrowRight :size="17" />
        </RouterLink>
      </div>
      <div class="topic-tiles">
        <RouterLink
          v-for="(topic, i) in featured"
          :key="topic.id"
          :to="{ path: '/practice', query: { topic: topic.id, direction: current } }"
          class="topic-card"
          :class="'tint-' + i"
        >
          <div class="row">
            <span class="topic-icon"><component :is="iconFor(topic.name)" /></span>
            <h3>{{ topic.name }}</h3>
            <ChevronRight class="arrow" />
          </div>
          <div class="tile-progress">
            <span>
              已练
              <b>{{ topic.done }}</b>
              / {{ topic.total }} 题
            </span>
            <span>{{ Math.round((topic.done / topic.total) * 100) }}%</span>
          </div>
          <div class="bar"><div :style="{ width: (topic.done / topic.total) * 100 + '%' }"></div></div>
        </RouterLink>
      </div>
      <div class="empty" v-if="!featured.length && !app.problem">还没有已发布的题目</div>
    </section>
  </div>
</template>
