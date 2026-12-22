<script setup lang="ts">
import { computed, ref } from 'vue'
import { Plus, Trash2, Save, Copy } from '@lucide/vue'
import { api, toast } from '../api'
import { useApp } from '../store'
import { item, trialSet, kinds, levels, copy, type Draft, type Material, type BankQuestion } from './types'

const props = defineProps<{
  initial: Draft
  previous: number
  materials: Material[]
  questions: BankQuestion[]
}>()
const emit = defineEmits<{ saved: [q: BankQuestion]; cancel: [] }>()
const app = useApp()
const draft = ref<Draft>(copy(props.initial))
const loading = ref(false)
const active = computed(() => props.materials.filter((m) => m.state === 'ACTIVE'))
const available = computed(() => active.value.filter((m) => m.topicId === draft.value.topicId))
const total = computed(() => draft.value.body.items.reduce((n, i) => n + Number(i.max), 0))
const similar = computed(() =>
  props.questions.filter(
    (q) => q.id !== props.previous && q.state !== 'ARCHIVED' && q.concept === draft.value.concept
  )
)
const find = (id: number) => active.value.find((m) => m.id === id)
const selection = ref<Record<number, string>>({})
const trials = computed(() => draft.value.body.trials)
function remove(n: number) {
  draft.value.body.items.splice(n, 1)
  for (const t of trials.value) t.scores.splice(n, 1)
  selection.value = {}
}
function add() {
  draft.value.body.items.push(item(available.value[0]?.id || 0))
  for (const t of trials.value) t.scores.push(t.type === '完整' ? 1 : 0)
}
function select(e: Event, index: number) {
  const el = e.target as HTMLTextAreaElement
  selection.value[index] = el.value.slice(el.selectionStart, el.selectionEnd).trim()
}
function resetTrials() {
  if (trials.value.length && !window.confirm('清除本次编辑的样例和预期分数？已保存的题目暂不受影响。')) return
  draft.value.body.trials = trialSet(draft.value.body.items)
}
async function submit() {
  if (loading.value) return
  loading.value = true
  try {
    const result = await api<BankQuestion>('/admin/questions?previous=' + props.previous, 'POST', draft.value)
    toast('已保存为待审核草稿')
    emit('saved', result)
  } finally {
    loading.value = false
  }
}
function resetSource(i: number) {
  draft.value.body.items[i].quote = ''
  selection.value[i] = ''
}
</script>
<template>
  <form class="stack" @submit.prevent="submit">
    <div class="surface stack">
      <div class="between wrap">
        <h3>{{ previous ? '修订题目' : '新建题目' }}</h3>
        <span class="tag">保存后需人工审核</span>
      </div>
      <div class="fields">
        <label>
          知识分类
          <select v-model="draft.topicId">
            <option v-for="t in app.topics" :key="t.id" :value="t.id">{{ t.name }}</option>
          </select>
        </label>
        <label>
          知识点
          <input v-model.trim="draft.concept" maxlength="80" placeholder="如，联合索引" required />
        </label>
        <label>
          题型
          <select v-model="draft.kind">
            <option v-for="k in kinds" :key="k">{{ k }}</option>
          </select>
        </label>
        <label>
          难度
          <select v-model="draft.difficulty">
            <option v-for="d in levels" :key="d">{{ d }}</option>
          </select>
        </label>
      </div>
      <details v-if="similar.length">
        <summary>查看同考点的 {{ similar.length }} 道题，核对是否重复</summary>
        <p v-for="q in similar" :key="q.id">#{{ q.id }} · {{ q.prompt }}</p>
      </details>
      <label>
        题干
        <textarea
          required
          v-model.trim="draft.prompt"
          maxlength="4000"
          placeholder="提供必要条件，可附代码或 SQL"
        ></textarea>
      </label>
      <label>
        参考答案
        <textarea required v-model.trim="draft.body.reference" rows="5" maxlength="8000"></textarea>
      </label>
      <label>
        提示
        <input
          required
          v-model.trim="draft.body.hint"
          maxlength="500"
          placeholder="给出思考方向，避免直接泄露答案"
        />
      </label>
      <label>
        题目来源
        <input
          required
          v-model.trim="draft.body.origin"
          maxlength="500"
          placeholder="记录出题灵感或改编出处"
        />
      </label>
    </div>
    <div class="between">
      <h3>评分要点 · 满分 {{ total }}</h3>
      <button class="secondary" type="button" @click="add" :disabled="draft.body.items.length >= 12">
        <Plus />
        增加评分项
      </button>
    </div>
    <div v-for="(it, i) in draft.body.items" :key="i" class="surface stack">
      <div class="between">
        <h4>评分项 {{ i + 1 }}</h4>
        <button
          type="button"
          class="icon"
          :disabled="draft.body.items.length === 1"
          @click="remove(i)"
          :aria-label="'删除评分项 ' + (i + 1)"
        >
          <Trash2 />
        </button>
      </div>
      <div class="row">
        <label class="grow">
          要点
          <input v-model.trim="it.point" maxlength="500" required />
        </label>
        <label style="width: 100px">
          满分
          <input type="number" min="0.5" max="100" step="0.5" required v-model.number="it.max" />
        </label>
      </div>
      <label>
        评分细则与等价答案
        <input required v-model.trim="it.grading" maxlength="500" />
      </label>
      <label>
        典型错误
        <input required v-model.trim="it.mistake" maxlength="500" />
      </label>
      <div class="fields">
        <label>
          遗漏时追问
          <input required v-model.trim="it.followUp" maxlength="300" />
        </label>
        <label>
          理解有误时澄清
          <input required v-model.trim="it.clarify" maxlength="300" />
        </label>
      </div>
      <label>
        评分依据
        <select v-model="it.materialId" @change="resetSource(i)">
          <option :value="0" disabled>选择已确认的资料</option>
          <option v-for="m in active" :key="m.id" :value="m.id">
            {{ app.topicName(m.topicId) }} · {{ m.title }} v{{ m.revision }}
          </option>
        </select>
      </label>
      <p class="warning" v-if="!find(it.materialId)">请在参考资料中录入或选择有效的资料版本。</p>
      <details v-else>
        <summary>展开正文并选取原文</summary>
        <textarea
          :aria-label="'原文 ' + (i + 1)"
          readonly
          :value="find(it.materialId)?.content"
          rows="7"
          @select="select($event, i)"
          @mouseup="select($event, i)"
        ></textarea>
        <button
          type="button"
          class="link"
          :disabled="!selection[i] || selection[i].length > 1200"
          @click="it.quote = selection[i]"
        >
          <Copy />
          引用选中片段（不超过 1200 字）
        </button>
      </details>
      <label>
        引用原文
        <textarea
          v-model.trim="it.quote"
          rows="2"
          required
          maxlength="1200"
          placeholder="选择上方资料中的连续原文，不可改写。"
        ></textarea>
      </label>
      <small v-if="it.quote" :class="find(it.materialId)?.content.includes(it.quote) ? 'done' : 'error'">
        {{ find(it.materialId)?.content.includes(it.quote) ? '已定位原文' : '在当前资料中找不到该片段' }}
      </small>
    </div>
    <div class="surface stack">
      <div class="between wrap">
        <h3>人工试评样例</h3>
        <button type="button" class="secondary" @click="resetTrials">
          {{ trials.length ? '重置样例' : '填写三类样例' }}
        </button>
      </div>
      <small class="muted">
        可先保存草稿。发布前须填写三类回答、每项预期分数、理由和后续动作，并核对试评结果。
      </small>
      <div v-for="trial in trials" :key="trial.type" class="notice stack-sm">
        <h4>{{ trial.type }}</h4>
        <label>
          样例回答
          <textarea v-model.trim="trial.answer" maxlength="4000"></textarea>
        </label>
        <div class="wrap">
          <label v-for="(it, i) in draft.body.items" :key="i" style="width: 116px">
            第 {{ i + 1 }} 项 / {{ it.max }} 分
            <input type="number" min="0" :max="it.max" step="0.5" v-model.number="trial.scores[i]" />
          </label>
        </div>
        <label>
          预期理由
          <input v-model.trim="trial.reason" maxlength="2000" />
        </label>
        <label>
          预期追问或转题条件
          <input v-model.trim="trial.next" maxlength="500" />
        </label>
      </div>
    </div>
    <div class="wrap edit-controls">
      <button class="secondary" type="button" @click="emit('cancel')">取消编辑</button>
      <button class="primary ml" :disabled="loading">
        <Save />
        {{ loading ? '保存中…' : '保存草稿' }}
      </button>
    </div>
  </form>
</template>
