<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import {
  Bookmark,
  ChevronLeft,
  Check,
  Lightbulb,
  BookOpen,
  Sparkles,
  RefreshCw,
  History,
  ArrowRight,
  ListPlus
} from '@lucide/vue'
import { useApp } from '../store'
import { api, dateLabel, toast } from '../api'
import type { Attempt, Progress } from '../types'
import GradeView from '../components/GradeView.vue'
import QuestionFeedback from '../components/QuestionFeedback.vue'

const app = useApp()
const route = useRoute()
const id = Number(route.params.id)
const current = computed(() => app.questions.find((x) => x.id === id))
const q = computed(() => current.value || selected.value?.question)
const progress = computed(() => q.value && app.status(q.value.family))
const answer = ref('')
const hint = ref('')
const attempts = ref<Attempt[]>([])
const selected = ref<Attempt | null>(null)
const previous = computed(() => attempts.value.find((x) => x.id < (selected.value?.id ?? 0)))
const busy = ref(false)
const detail = ref(false)
const comparable = computed(
  () => q.value && selected.value && q.value.revision === selected.value.question.revision
)
const next = computed(
  () =>
    app.questions
      .filter((x) => x.id !== id && x.topicId === q.value?.topicId)
      .sort((a, b) => Number(!!app.status(a.family)?.attempts) - Number(!!app.status(b.family)?.attempts))[0]
)
let requestId = crypto.randomUUID()
let lastPayload = ''
onMounted(async () => {
  if (!q.value && !route.query.history) return
  attempts.value = await api<Attempt[]>('/practice/' + id)
  if (route.query.history && attempts.value.length) selected.value = attempts.value[0]
})

async function older() {
  const last = attempts.value.at(-1)
  if (!last || busy.value) return
  busy.value = true
  try {
    const more = await api<Attempt[]>('/practice/' + id + '?before=' + last.id)
    attempts.value.push(...more)
  } finally {
    busy.value = false
  }
}

async function flag(field: 'favorite' | 'review') {
  const value = !progress.value?.[field]
  app.progress = await api<Progress[]>('/progress/' + id, 'PUT', { field, value })
  toast((value ? '已加入' : '已移出') + (field === 'favorite' ? '收藏' : '待复习'))
}
async function getHint() {
  hint.value = (await api<{ hint: string }>('/questions/' + id + '/hint')).hint
}
async function submit(mode: 'SELF' | 'AI') {
  if (busy.value || !answer.value.trim()) return
  busy.value = true
  try {
    const key = mode + answer.value
    if (lastPayload && key !== lastPayload) requestId = crypto.randomUUID()
    lastPayload = key
    const attempt = await api<Attempt>('/practice/' + id, 'POST', {
      mode,
      answer: answer.value,
      usedHint: !!hint.value,
      requestId
    })
    selected.value = attempt
    attempts.value = [attempt, ...attempts.value.filter((a) => a.id !== attempt.id)]
    detail.value = !!previous.value
    await app.refresh()
  } finally {
    busy.value = false
  }
}
async function update(rating?: string) {
  if (!selected.value || busy.value) return
  busy.value = true
  try {
    const url = '/practice/attempts/' + selected.value.id
    const x = rating
      ? await api<Attempt>(url + '/rating', 'PUT', { value: rating })
      : await api<Attempt>(url + '/retry', 'POST')
    selected.value = x
    attempts.value = attempts.value.map((a) => (a.id === x.id ? x : a))
    await app.refresh()
    if (rating) toast(rating === 'REVIEW' ? '已加入待复习' : '已标记掌握')
  } finally {
    busy.value = false
  }
}
function again() {
  selected.value = null
  answer.value = ''
  hint.value = ''
  requestId = crypto.randomUUID()
  detail.value = false
  window.scrollTo({ top: 0, behavior: 'smooth' })
}
function selectAnswer(a: Attempt) {
  selected.value = a
  detail.value = false
}
</script>

<template>
  <section class="page stack">
    <div class="between">
      <RouterLink class="more" :to="q ? '/practice?topic=' + q.topicId : '/practice'">
        <ChevronLeft :size="16" />
        返回题库
      </RouterLink>
      <div class="row" v-if="current">
        <button class="link" @click="flag('favorite')">
          <Bookmark :fill="progress?.favorite ? 'currentColor' : 'none'" />
          {{ progress?.favorite ? '已收藏' : '收藏' }}
        </button>
        <button class="link" @click="flag('review')">
          <ListPlus />
          {{ progress?.review ? '移出复习' : '待复习' }}
        </button>
      </div>
    </div>
    <div v-if="!q" class="empty">这道题当前不可用，请返回题库重新选题。</div>
    <div v-else class="workspace">
      <div class="stack">
        <div class="surface stack">
          <div class="wrap meta-line">
            <span class="tag" :class="q.difficulty">{{ q.difficulty }}</span>
            {{ app.topicName(q.topicId) }} / {{ q.concept }}
            <span class="ml">{{ q.kind }} · v{{ selected?.question.revision || q.revision }}</span>
          </div>
          <RouterLink
            v-if="selected ? selected.originInterview : progress?.originInterview"
            class="link"
            :to="'/reports/' + (selected ? selected.originInterview : progress?.originInterview)"
          >
            回看来源面试报告
            <ArrowRight />
          </RouterLink>
          <h2 class="prompt">{{ selected?.question.prompt || q.prompt }}</h2>
          <template v-if="!selected">
            <div class="between">
              <h4>我的回答</h4>
              <button class="link" :disabled="!!hint || busy" @click="getHint">
                <Lightbulb />
                {{ hint ? '已使用提示' : '给我提示' }}
              </button>
            </div>
            <p v-if="hint" class="notice">{{ hint }}</p>
            <textarea
              v-model="answer"
              aria-label="我的回答"
              placeholder="像面试一样，先给结论，再说明理由…"
              maxlength="4000"
              rows="7"
              :disabled="busy"
            ></textarea>
            <div class="between wrap">
              <small class="muted">{{ answer.length }} / 4000</small>
              <div class="wrap">
                <button class="secondary" @click="submit('SELF')" :disabled="!answer.trim() || busy">
                  <BookOpen />
                  自测对照
                </button>
                <button class="primary" @click="submit('AI')" :disabled="!answer.trim() || busy">
                  <Sparkles />
                  {{ busy ? '提交中…' : 'AI 评练' }}
                </button>
              </div>
            </div>
            <small class="muted">
              自测可直接核对参考要点。选择 AI
              评练会把题目、评分依据和你的回答发送给第三方模型，请勿填写敏感信息。
            </small>
          </template>
          <template v-else>
            <div class="between">
              <h4>我的回答</h4>
              <small class="muted">
                {{ dateLabel(selected.createdAt) }} {{ selected.usedHint ? '· 已用提示' : '' }}
              </small>
            </div>
            <pre class="notice">{{ selected.answer }}</pre>
            <p v-if="selected.correction" class="warning">题目纠错 · {{ selected.correction }}</p>
            <p v-if="!current" class="muted">题目已停用，保留历史作答供回看。</p>
            <div class="wrap">
              <button v-if="current" class="secondary" @click="again" :disabled="busy">
                <RefreshCw />
                重新作答
              </button>
              <RouterLink v-if="next" :to="'/practice/' + next.id" class="link ml">
                下一题
                <ArrowRight />
              </RouterLink>
            </div>
          </template>
        </div>
        <template v-if="selected">
          <div class="surface stack" v-if="selected.mode === 'AI'">
            <GradeView v-if="selected.result" :result="selected.result" />
            <template v-else>
              <h3>已保存回答，等待评价</h3>
              <p class="muted">模型暂未返回评价。可以先自评，也可以稍后在练习记录里重试。</p>
              <button v-if="current" class="secondary" @click="update()" :disabled="busy">
                {{ busy ? '正在评价…' : '重试 AI 评价' }}
              </button>
            </template>
          </div>
          <div class="surface stack">
            <h3>参考解析</h3>
            <pre>{{ selected.explanation.reference }}</pre>
            <details v-for="(s, i) in selected.explanation.sources" :key="i">
              <summary>依据 {{ i + 1 }} · {{ s.title }} v{{ s.revision }}</summary>
              <p class="notice">{{ s.withdrawn ? '资料已撤回' : s.quote }}</p>
              <a v-if="s.url" :href="s.url" target="_blank" rel="noopener noreferrer" class="link">
                查看来源
              </a>
            </details>
            <div class="wrap">
              <span class="muted">自我评价</span>
              <button class="secondary" @click="update('MASTERED')" :disabled="busy">
                <Check v-if="selected.selfRating === 'MASTERED'" class="done" />
                已掌握
              </button>
              <button class="secondary" @click="update('REVIEW')" :disabled="busy">
                <Check v-if="selected.selfRating === 'REVIEW'" class="done" />
                需复习
              </button>
            </div>
            <QuestionFeedback :id="selected.question.id" />
          </div>
        </template>
      </div>
      <aside class="stack">
        <div class="surface stack">
          <h3 class="row">
            <History :size="19" />
            练习记录
          </h3>
          <p v-if="!attempts.length" class="muted">第一次提交后，可以在这里回看回答和评分。</p>
          <button
            :disabled="busy"
            class="history-item"
            v-for="a in attempts"
            :key="a.id"
            @click="selectAnswer(a)"
            :class="{ active: selected?.id === a.id }"
          >
            <span class="between">
              <span>{{ a.mode === 'AI' ? 'AI 评练' : '自测' }} · v{{ a.question.revision }}</span>
              <b class="accent">
                {{
                  a.result?.max
                    ? a.result.score + ' / ' + a.result.max
                    : a.selfRating === 'MASTERED'
                      ? '已掌握'
                      : a.selfRating === 'REVIEW'
                        ? '需复习'
                        : a.mode === 'AI'
                          ? '待评价'
                          : '待自评'
                }}
              </b>
            </span>
            <small class="muted">
              {{ dateLabel(a.createdAt) }}{{ a.originInterview ? ' · 面试复习' : '' }}
            </small>
          </button>
          <button
            v-if="progress && progress.attempts > attempts.length"
            class="link"
            :disabled="busy"
            @click="older"
          >
            加载更早记录
          </button>
          <button v-if="selected && previous" @click="detail = !detail" class="link">
            {{ detail ? '收起对比' : '对比上一次回答' }}
          </button>
          <small v-if="selected && !comparable" class="muted">
            当前查看的是旧版本，新练习将采用最新题目。
          </small>
        </div>
        <div v-if="detail && previous && selected" class="surface stack-sm">
          <h4>上一次回答 · v{{ previous.question.revision }}</h4>
          <pre class="muted">{{ previous.answer }}</pre>
          <template
            v-if="previous.result && selected.result && previous.question.id === selected.question.id"
          >
            <div class="notice" v-for="m in previous.result.items" :key="m.index">
              要点 {{ m.index + 1 }} · {{ m.status }} → {{ selected.result.items[m.index]?.status }}
            </div>
          </template>
          <small v-else class="muted">评分项对比需要同一题目版本的两次 AI 评价。</small>
        </div>
      </aside>
    </div>
  </section>
</template>
