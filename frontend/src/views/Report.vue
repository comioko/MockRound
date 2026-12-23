<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight, AudioLines, ChevronLeft, RefreshCw, ListPlus } from '@lucide/vue'
import { api, dateLabel, toast } from '../api'
import { useApp } from '../store'
import { interviewName, preparationLink, type Report } from '../interviews'
import { nextPractice, canCompareScores } from '../review'
import ReportHighlights from '../components/ReportHighlights.vue'
import Rehearsals from '../components/Rehearsals.vue'
import CoachReport from '../components/CoachReport.vue'
import type { Question } from '../types'
import GradeView from '../components/GradeView.vue'
import QuestionFeedback from '../components/QuestionFeedback.vue'

const id = Number(useRoute().params.id)
const app = useApp()
const router = useRouter()
const report = ref<Report>()
const retrying = ref(-1)
const active = ref(0)
const entry = computed(() => report.value?.entries[active.value])
const assigning = ref(false)
const practice = computed(() => entry.value && nextPractice(entry.value, app.questions))
const hasSupplement = computed(() => entry.value?.answers.slice(1).some((a) => !a.skipped))
const comparable = computed(() => canCompareScores(entry.value))
const intro = computed(() => report.value?.background.intro)
const projectAnswers = computed(() => {
  const background = report.value?.background
  return background?.projectDialogue?.answers.length
    ? background.projectDialogue.answers
    : background?.projectAnswer
      ? [background.projectAnswer]
      : []
})
const projectNotice = computed(() => {
  const outcome = report.value?.background.projectDialogue?.outcome
  if (outcome === 'UNAVAILABLE') return '项目追问服务暂不可用，已保留回答并继续技术题。'
  if (outcome === 'INVALID') return '未获得合适的项目追问，已保留回答并继续技术题。'
  if (outcome === 'RECOVERED') return '项目追问等待超时，恢复后已保留回答并继续技术题。'
  return ''
})
const sums = computed(() =>
  report.value?.topics.reduce((x, t) => ({ score: x.score + t.score, max: x.max + t.max }), {
    score: 0,
    max: 0
  })
)
const metric = computed(() =>
  sums.value?.max ? Math.round((sums.value.score / sums.value.max) * 100) + '%' : '暂无可评数据'
)
const count = (outcome: string) => report.value?.entries.filter((x) => x.outcome === outcome).length || 0
const uncertain = computed(() =>
  report.value?.entries.reduce(
    (total, e) => total + (e.result?.items.filter((i) => i.status === '待核查').length || 0),
    0
  )
)
const panel = ref<HTMLDivElement>()

function pick(i: number, scroll = false) {
  active.value = i
  if (scroll || window.innerWidth < 851) panel.value?.scrollIntoView({ behavior: 'smooth' })
}
async function retry(initial = false) {
  if (retrying.value >= 0) return
  const index = active.value
  retrying.value = index
  try {
    report.value = await api<Report>(
      '/interviews/' + id + (initial ? '/retry-initial/' : '/retry/') + index,
      'POST'
    )
  } finally {
    retrying.value = -1
  }
}
async function assign(start: boolean, index = active.value) {
  if (assigning.value) return
  assigning.value = true
  try {
    const question = await api<Question>('/interviews/' + id + '/review/' + index, 'POST')
    await app.refresh()
    if (start) await router.push('/practice/' + question.id)
    else toast('已加入待复习 · ' + question.concept)
  } finally {
    assigning.value = false
  }
}
onMounted(async () => {
  report.value = await api<Report>('/interviews/' + id + '/report')
})
</script>
<template>
  <section v-if="report" class="page stack">
    <RouterLink class="more" to="/reports">
      <ChevronLeft :size="17" />
      全部面试
    </RouterLink>
    <div class="between wrap">
      <div class="stack-sm">
        <h1>{{ interviewName(report.session) }}{{ report.background.coaching ? '点评' : '报告' }}</h1>
        <p class="muted small">
          {{ dateLabel(report.session.createdAt) }} ·
          {{ report.background.coaching ? report.session.direction : report.session.difficulty + '难度' }} ·
          {{ report.session.guided ? '辅导模式' : '模拟模式'
          }}{{ report.session.tailored ? ' · 岗位组卷' : ''
          }}{{
            report.background.coaching
              ? ''
              : report.session.questionMode === 'AI'
                ? ' · AI 动态出题'
                : ' · 题库抽题'
          }}
          · #{{ id }}
        </p>
      </div>
      <RouterLink class="secondary" :to="preparationLink(report.session)">
        <AudioLines />
        再来一场
      </RouterLink>
    </div>
    <CoachReport v-if="report.background.coaching" v-model="report" />
    <template v-else>
      <div class="surface report-overview">
        <div class="stack-sm">
          <span class="muted">已评要点得分率</span>
          <strong class="metric">{{ metric }}</strong>
          <span v-if="sums?.max" class="accent">{{ sums.score }} / {{ sums.max }} 分</span>
          <p class="muted small">
            已答 {{ report.session.answered }} / {{ report.session.count }} 道技术主问题 ·
            {{ report.session.followUps }} 次追问
          </p>
          <div class="wrap small muted">
            <span v-for="s in ['已跳过', '未考查', '待评价']" :key="s">{{ s }} {{ count(s) }}</span>
            <span>待核查 {{ uncertain }} 项</span>
          </div>
        </div>
        <div class="stack-sm">
          <button
            v-for="t in report.topics"
            :key="t.name"
            class="topic-score"
            @click="pick(report.entries.findIndex((e) => e.topic === t.name))"
          >
            <div class="between">
              <span>{{ t.name }}</span>
              <small class="muted">
                已评 {{ t.assessed }} / {{ t.applicable }} 项 ·
                {{ t.max ? t.score + ' / ' + t.max + ' 分' : '暂无可评数据' }}
              </small>
            </div>
            <div class="bar"><div :style="{ width: (t.max ? (t.score / t.max) * 100 : 0) + '%' }"></div></div>
          </button>
        </div>
      </div>
      <ReportHighlights
        :entries="report.entries"
        :busy="assigning"
        @select="pick($event, true)"
        @practice="assign(true, $event)"
      />
      <details class="surface" v-if="intro">
        <summary>自我介绍 · 不计技术分</summary>
        <div class="stack-sm">
          <h4>{{ intro.question }}</h4>
          <pre class="notice">{{ intro.skipped ? '已跳过' : intro.text }}</pre>
        </div>
      </details>
      <details class="surface stack" v-if="projectAnswers.length" open>
        <summary>项目经历 · 不计技术分</summary>
        <div v-for="(a, index) in projectAnswers" :key="a.roundId" class="stack-sm">
          <span class="small accent">{{ index ? '项目追问 ' + index : '项目初答' }}</span>
          <h4>{{ a.question }}</h4>
          <p v-if="index && a.trigger" class="small muted">针对上一轮回答「{{ a.trigger }}」</p>
          <pre class="notice">{{ a.skipped ? '已跳过' : a.text }}</pre>
        </div>
        <p v-if="projectNotice" class="notice small">{{ projectNotice }}</p>
      </details>
      <div class="report-layout">
        <aside class="surface stack-sm">
          <h3>逐题回看</h3>
          <button
            v-for="(e, i) in report.entries"
            :key="e.question.family + i"
            @click="pick(i)"
            class="history-item"
            :class="{ active: active === i }"
          >
            <span class="between">
              <span>{{ i + 1 }}. {{ e.topic }}</span>
              <span class="accent">
                {{ e.result?.max ? e.result.score + ' / ' + e.result.max : e.outcome }}
              </span>
            </span>
            <small class="muted">{{ e.question.concept }}</small>
          </button>
        </aside>
        <div class="stack" ref="panel">
          <template v-if="entry">
            <div class="surface stack">
              <div class="meta-line wrap">
                <span class="tag">{{ entry.outcome }}</span>
                <span v-if="entry.questionOrigin === 'AI'" class="tag">AI 动态题</span>
                <span v-else-if="entry.questionOrigin === 'FALLBACK'" class="tag amber">备用题</span>
                {{ entry.topic }} · {{ entry.question.concept }} · v{{ entry.question.revision }}
              </div>
              <p v-if="entry.generationNotice" class="notice small">{{ entry.generationNotice }}</p>
              <h3 class="prompt">{{ entry.question.prompt }}</h3>
              <Rehearsals :entry="entry" />
              <div v-if="comparable" class="wrap small muted">
                <span class="tag">初答 {{ entry.initial?.score }} / {{ entry.initial?.max }}</span>
                <ArrowRight :size="15" />
                <span class="tag green">补答后 {{ entry.result?.score }} / {{ entry.result?.max }}</span>
                最终只计一次
              </div>
              <p v-if="entry.initialRetried" class="small muted">
                初答分来自面试结束后的单独补评，未使用追问或补答内容。
              </p>
              <div v-else-if="hasSupplement && entry.result && !entry.initial" class="notice stack-sm">
                <p>本题缺少初答评分。可让模型只评估第一轮回答，补充前后对照，最终得分保持不变。</p>
                <button class="secondary" @click="retry(true)" :disabled="retrying >= 0">
                  <RefreshCw />
                  {{ retrying === active ? '正在补评…' : '补评初答' }}
                </button>
              </div>
              <p v-if="entry.correction" class="warning">题目更新说明 · {{ entry.correction }}</p>
              <div v-for="(a, n) in entry.answers" :key="a.roundId" class="stack-sm">
                <h4 v-if="n" class="accent">追问 {{ n }} · {{ a.question }}</h4>
                <span v-if="a.trigger && n" class="muted small">针对回答「{{ a.trigger }}」</span>
                <div class="notice stack-sm">
                  <small class="muted">
                    {{ a.skipped ? '已跳过' : a.inputMode === 'VOICE' ? '语音转写 · 已确认' : '文字作答' }}
                  </small>
                  <pre v-if="!a.skipped">{{ a.text }}</pre>
                </div>
              </div>
              <p class="muted" v-if="entry.outcome === '未考查'">本场提前结束，这道题未进入得分统计。</p>
              <div v-if="entry.outcome === '待评价'" class="stack-sm">
                <p class="muted">回答已保存，尚未取得有效评分。此题暂不计入得分率。</p>
                <button class="secondary" @click="retry()" :disabled="retrying >= 0">
                  <RefreshCw />
                  {{ retrying === active ? '重新评价中…' : '重新评价' }}
                </button>
              </div>
            </div>
            <div v-if="entry.result" class="surface"><GradeView :result="entry.result" /></div>
            <div class="surface stack">
              <template v-if="entry.explanation">
                <h3>参考答案</h3>
                <pre>{{ entry.explanation.reference }}</pre>
                <details v-for="(source, i) in entry.explanation.sources" :key="source.id + '-' + i">
                  <summary>依据 {{ i + 1 }} · {{ source.title }}</summary>
                  <p v-if="source.withdrawn" class="warning small">资料已撤回，等待复核。</p>
                  <template v-else>
                    <pre class="notice">{{ source.quote }}</pre>
                    <a
                      v-if="source.url"
                      :href="source.url"
                      target="_blank"
                      rel="noopener noreferrer"
                      class="link"
                    >
                      查看来源
                    </a>
                  </template>
                </details>
              </template>
              <div v-if="practice" class="wrap">
                <button @click="assign(false)" class="secondary" :disabled="assigning">
                  <ListPlus />
                  加入待复习
                </button>
                <button @click="assign(true)" class="primary" :disabled="assigning">
                  {{ practice.family === entry.question.family ? '重答原题' : '同考点再练' }}
                  <ArrowRight />
                </button>
              </div>
              <div v-else class="stack-sm">
                <p class="small muted">该考点尚无专项练习题，可以继续同方向模拟面试。</p>
                <RouterLink class="link" :to="preparationLink(report.session)">
                  继续同方向模拟
                  <ArrowRight :size="16" />
                </RouterLink>
              </div>
              <QuestionFeedback
                v-if="entry.question.id > 0"
                :id="entry.question.id"
                :key="entry.question.id"
              />
            </div>
          </template>
        </div>
      </div>
    </template>
  </section>
  <div v-else class="empty">
    正在加载报告…
    <RouterLink to="/reports" class="link">返回全部面试</RouterLink>
  </div>
</template>
