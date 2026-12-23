<script setup lang="ts">
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { Sparkles, Check, Plus, FileText, RotateCcw } from '@lucide/vue'
import { api } from '../api'
import { useApp } from '../store'
import type { Focus, Matches, QuestionMode } from '../interviews'

const props = defineProps<{
  direction: string
  difficulty: string
  llm: boolean
  questionMode: QuestionMode
}>()
const picks = defineModel<Focus[]>({ required: true })
const pending = defineModel<boolean>('pending', { required: true })
const app = useApp()
const examples: Record<string, { label: string; description: string }> = {
  'Java 后端': {
    label: 'Java 实习',
    description:
      'Java 后端实习生，掌握 Spring 事务、MySQL 联合索引，熟悉 Redis 过期策略，有 Kafka 使用经验优先。'
  },
  数据库开发: {
    label: '数据库开发',
    description: '能分析 MySQL 联合索引与索引维护成本，了解 Redis 过期策略，有 MongoDB 使用经验优先。'
  },
  前端开发: {
    label: '前端开发',
    description: '掌握 HTTP 状态码和 TCP 三次握手，熟悉 JavaScript 与 Vue，能独立开发页面。'
  },
  'Python 开发': {
    label: 'Python 开发',
    description:
      'Python 开发实习生，了解可变默认参数、浅拷贝与嵌套对象、异步任务与阻塞调用，能分析 HTTP 状态码和 MySQL 联合索引。'
  },
  'Go 开发': {
    label: 'Go 开发',
    description:
      'Go 开发实习生，理解切片共享与追加、map 查询与存在判断、channel 关闭与接收，掌握 TCP 三次握手。'
  },
  'C++ 开发': {
    label: 'C++ 开发',
    description:
      'C++ 开发实习生，理解 RAII 与作用域释放、unique_ptr 所有权转移、vector 扩容与引用失效，了解进程线程。'
  },
  软件测试: {
    label: '软件测试',
    description: '能用边界值设计测试，理解 HTTP 状态码和幂等语义，有自动化测试经验优先。'
  }
}
const example = computed(() => examples[props.direction])
const text = defineModel<string>('description', { required: true })
const offline = ref(false)
const results = ref<Matches>()
const manual = ref(false)
let request: AbortController | undefined

const same = (a: Focus, b: Focus) => a.topicId === b.topicId && a.concept === b.concept
const pool = computed(() => {
  if (props.questionMode === 'AI') {
    const focuses = app.interviewTracks.find((t) => t.direction === props.direction)?.focuses || []
    const groups = new Map<number, { topic: { id: number; name: string }; concepts: string[] }>()
    for (const f of focuses) {
      if (props.difficulty !== '综合' && f.difficulty !== props.difficulty) continue
      const group = groups.get(f.topicId) || { topic: { id: f.topicId, name: f.topic }, concepts: [] }
      if (!group.concepts.includes(f.concept)) group.concepts.push(f.concept)
      groups.set(f.topicId, group)
    }
    return [...groups.values()]
  }
  return app.topics
    .filter((t) => t.directions.split(',').includes(props.direction))
    .map((t) => ({
      topic: t,
      concepts: [
        ...new Set(
          app.questions
            .filter(
              (q) => q.topicId === t.id && (props.difficulty === '综合' || q.difficulty === props.difficulty)
            )
            .map((q) => q.concept)
        )
      ]
    }))
    .filter((t) => t.concepts.length)
})
const selected = (f: Focus) => picks.value.some((item) => same(item, f))
const inferred = computed(() => results.value?.matches || [])
const added = computed(() => picks.value.filter((p) => !inferred.value.some((m) => same(m, p))))
function toggle(f: Focus) {
  if (selected(f)) picks.value = picks.value.filter((item) => !same(item, f))
  else if (picks.value.length < 10) picks.value = [...picks.value, { topicId: f.topicId, concept: f.concept }]
}
function clear() {
  text.value = ''
  manual.value = false
  reset()
}
function reset() {
  request?.abort()
  request = undefined
  results.value = undefined
  picks.value = []
  pending.value = false
}
watch([() => props.direction, () => props.difficulty], reset, { flush: 'sync' })
watch(
  () => props.direction,
  () => {
    if (props.questionMode === 'AI') text.value = ''
  },
  { flush: 'sync' }
)
watch(() => props.questionMode, clear, { flush: 'sync' })
watch(example, (next, previous) => {
  if (props.questionMode === 'BANK' && previous && text.value === previous.description)
    text.value = next?.description || ''
})
watch([text, offline], () => {
  if (results.value || pending.value) reset()
})
onBeforeUnmount(() => request?.abort())
async function match() {
  if (!text.value.trim() || pending.value) return
  const controller = new AbortController()
  request = controller
  pending.value = true
  try {
    const data = await api<Matches>(
      '/interviews/match',
      'POST',
      {
        description: text.value.trim(),
        direction: props.direction,
        difficulty: props.difficulty,
        questionMode: props.questionMode,
        localOnly: offline.value || !props.llm
      },
      controller.signal
    )
    if (controller.signal.aborted) return
    results.value = data
    picks.value = data.matches.slice(0, 10).map(({ topicId, concept }) => ({ topicId, concept }))
    manual.value = !data.matches.length
  } finally {
    if (request === controller) pending.value = false
  }
}
</script>
<template>
  <section class="job-plan stack-sm">
    <div class="between wrap">
      <label for="job-text" class="row">
        <FileText :size="17" />
        岗位描述（JD）
      </label>
      <button v-if="!text && example" type="button" class="link" @click="text = example.description">
        填入 {{ example.label }}示例
      </button>
      <button v-else-if="text" type="button" class="more" @click="clear">
        <RotateCcw :size="15" />
        清空
      </button>
    </div>
    <textarea
      id="job-text"
      v-model="text"
      maxlength="4000"
      rows="4"
      placeholder="粘贴职位要求，或直接在下方选择考点。请先删去姓名、联系方式等个人信息。"
    ></textarea>
    <div class="between wrap">
      <label v-if="llm" class="row">
        <input type="checkbox" v-model="offline" :disabled="pending" />
        仅按关键词匹配
      </label>
      <span v-else class="small muted">当前使用关键词匹配</span>
      <button type="button" class="secondary" :disabled="!text.trim() || pending" @click="match">
        <Sparkles :size="17" />
        {{ pending ? '正在匹配…' : !llm || offline ? '匹配考点' : 'AI 匹配考点' }}
      </button>
    </div>
    <small class="muted">
      {{
        llm && !offline ? '点击 AI 匹配会把岗位描述发送给第三方模型。' : '关键词匹配在本站完成。'
      }}不保存岗位原文。{{
        questionMode === 'AI'
          ? '确认后根据所选考点生成本场题目，岗位要求只用于本次出题。'
          : '面试从已发布题目中抽取。'
      }}
    </small>
    <div v-if="results" class="notice stack-sm" aria-live="polite">
      <div class="between wrap">
        <strong>匹配到 {{ inferred.length }} 个考点</strong>
        <span class="tag">{{ results.usedModel ? 'AI 与关键词匹配' : '关键词匹配' }}</span>
      </div>
      <span v-if="!results.usedModel && llm && !offline" class="small muted">
        未获得有效模型结果，已使用本地匹配。
      </span>
      <span v-if="!inferred.length" class="small">本方向及难度暂无明确匹配，试试调整要求或自己选择。</span>
      <label v-for="m in inferred" :key="m.topicId + m.concept" class="match-line">
        <input
          type="checkbox"
          :checked="selected(m)"
          :disabled="picks.length >= 10 && !selected(m)"
          @change="toggle(m)"
        />
        <span class="grow">
          {{ m.concept }}
          <small class="muted">{{ app.topicName(m.topicId) }} · 来自「{{ m.evidence }}」</small>
        </span>
      </label>
      <div v-if="results.gaps.length" class="stack-sm small">
        <span class="muted">当前范围未匹配，不计入本轮</span>
        <div class="wrap">
          <span class="tag amber" v-for="g in results.gaps" :key="g">{{ g }}</span>
        </div>
      </div>
    </div>
    <div class="wrap" v-if="added.length">
      <button
        class="secondary"
        v-for="f in added"
        :key="f.topicId + f.concept"
        type="button"
        @click="toggle(f)"
        :aria-label="'移除' + f.concept"
      >
        {{ f.concept }} ×
      </button>
    </div>
    <button type="button" class="link" @click="manual = !manual" :aria-expanded="manual" :disabled="pending">
      <Plus v-if="!manual" />
      {{ manual ? '收起考点' : '手动选择考点' }}
    </button>
    <div v-if="manual" class="stack-sm">
      <p v-if="!pool.length" class="warning">
        没有符合该难度的{{ questionMode === 'AI' ? '考点' : '题目' }}，请调整难度。
      </p>
      <div v-for="t in pool" :key="t.topic.id">
        <b class="small">{{ t.topic.name }}</b>
        <div class="chips wrap">
          <button
            v-for="name in t.concepts"
            :key="name"
            type="button"
            class="row"
            :class="{ active: selected({ topicId: t.topic.id, concept: name }) }"
            :aria-pressed="selected({ topicId: t.topic.id, concept: name })"
            :disabled="pending || (picks.length >= 10 && !selected({ topicId: t.topic.id, concept: name }))"
            @click="toggle({ topicId: t.topic.id, concept: name })"
          >
            <Check v-if="selected({ topicId: t.topic.id, concept: name })" :size="14" />
            {{ name }}
          </button>
        </div>
      </div>
    </div>
    <small v-if="picks.length" class="muted">更改方向或难度将清空已选考点。</small>
    <p class="small accent" aria-live="polite">
      已选 {{ picks.length }} / 10 个考点，每个考点{{ questionMode === 'AI' ? '生成' : '抽' }} 1 题
    </p>
  </section>
</template>
<style scoped>
.match-line {
  flex-direction: row;
  align-items: center;
  cursor: pointer;
  padding: 7px 0;
  border-top: 1px solid var(--line);
  overflow-wrap: anywhere;
}
.match-line small {
  display: block;
}
.chips {
  margin: 6px 0;
}
.tag,
.chips button {
  white-space: normal;
  overflow-wrap: anywhere;
  max-width: 100%;
}
.match-line input {
  flex-shrink: 0;
}
</style>
