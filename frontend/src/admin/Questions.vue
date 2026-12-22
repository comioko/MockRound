<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Plus, Sparkles, ArrowLeft, Check, Trash2, Ban, Pencil, RefreshCw, ArrowRight } from '@lucide/vue'
import { api, toast } from '../api'
import { useApp } from '../store'
import DraftEditor from './DraftEditor.vue'
import TrialPanel from './TrialPanel.vue'
import {
  labels,
  levels,
  kinds,
  blank,
  copy,
  type Draft,
  type Material,
  type BankQuestion,
  type Preview
} from './types'

const props = defineProps<{
  questions: BankQuestion[]
  materials: Material[]
  source?: { id: number; excerpt: string }
}>()
const emit = defineEmits<{ saved: [] }>()
const app = useApp()
const section = ref<'list' | 'edit' | 'generate' | 'review'>('list')
const query = ref('')
const status = ref('CURRENT')
const topic = ref(0)
const difficulty = ref('')
const selection = ref<BankQuestion>()
const draft = ref<Draft>()
const previous = ref(0)
const note = ref('')
const invalid = ref<number[]>([])
const busy = ref(false)
const approved = ref(false)
const form = ref({
  materialId: 0,
  topicId: 0,
  excerpt: '',
  concept: '',
  difficulty: '基础',
  kind: '原理解释',
  count: 1
})
const previews = ref<Draft[]>([])
const reason = ref('')
const fromPreview = ref(-1)
const candidates = computed(() => props.materials.filter((m) => m.state === 'ACTIVE'))
const activeMaterial = computed(() => candidates.value.find((m) => m.id === form.value.materialId))
const refs = (q: BankQuestion) =>
  q.body.items.map((it) => props.materials.find((m) => m.id === it.materialId))
const stale = (q: BankQuestion) => refs(q).some((m) => m?.state !== 'ACTIVE')
const list = computed(() =>
  props.questions.filter(
    (q) =>
      (!status.value ||
        (status.value === 'CURRENT'
          ? ['DRAFT', 'PUBLISHED'].includes(q.state)
          : status.value === 'STALE'
            ? stale(q)
            : q.state === status.value)) &&
      (!topic.value || topic.value === q.topicId) &&
      (!difficulty.value || difficulty.value === q.difficulty) &&
      (q.prompt + q.concept + '#' + q.id).toLowerCase().includes(query.value.toLowerCase())
  )
)
const total = computed(() => selection.value?.body.items.reduce((sum, it) => sum + it.max, 0))
const selectedBody = ref<HTMLTextAreaElement>()

function go(s: typeof section.value) {
  section.value = s
  window.scrollTo({ top: 0 })
}
function edit(existing?: BankQuestion, index = -1) {
  previous.value = existing?.id || 0
  fromPreview.value = index
  if (existing) {
    const { topicId, concept, difficulty, kind, prompt, body } = existing
    draft.value = copy({ topicId, concept, difficulty, kind, prompt, body })
  } else if (index >= 0) draft.value = copy(previews.value[index])
  else {
    const tid = topic.value || app.topics[0]?.id || 0
    draft.value = blank(tid, candidates.value.find((m) => m.topicId === tid)?.id || 0)
  }
  go('edit')
}
function inspect(q: BankQuestion) {
  selection.value = q
  note.value = ''
  invalid.value = []
  approved.value = false
  go('review')
}
function saved(q: BankQuestion) {
  if (fromPreview.value >= 0) previews.value.splice(fromPreview.value, 1)
  emit('saved')
  inspect(q)
}
function choose(id: number, excerpt?: string) {
  const m = candidates.value.find((s) => s.id === id)
  if (!m) return
  form.value.materialId = id
  form.value.topicId = m.topicId
  form.value.excerpt = excerpt || m.content
}
function generate() {
  if (!form.value.materialId && candidates.value.length) choose(candidates.value[0].id)
  go('generate')
}
watch(
  () => props.source,
  (s) => {
    if (s) {
      choose(s.id, s.excerpt)
      go('generate')
    }
  }
)
function clip() {
  const el = selectedBody.value
  const text = el?.value.slice(el.selectionStart, el.selectionEnd).trim()
  if (text) form.value.excerpt = text
}
async function create(index = -1) {
  if (busy.value) return
  busy.value = true
  try {
    const avoid = previews.value.map((d) => d.prompt).join('\n')
    const request = index < 0 ? form.value : { ...form.value, count: 1 }
    const result = await api<Preview>('/admin/questions/generate', 'POST', { ...request, avoid })
    reason.value = result.reason
    if (index < 0) previews.value.push(...result.drafts)
    else if (result.drafts.length) previews.value[index] = result.drafts[0]
    if (result.drafts.length) toast('已生成 ' + result.drafts.length + ' 道候选题，编辑并保存后进入草稿库')
  } finally {
    busy.value = false
  }
}
async function review(action: 'PUBLISH' | 'REJECT' | 'DISABLE' | 'DELETE') {
  const q = selection.value
  if (!q || busy.value) return
  if (action === 'DELETE' && !window.confirm('确定删除这份未发布的草稿吗？')) return
  if (action === 'DISABLE' && !window.confirm('停用后学生将无法再选择此题的新练习，继续吗？')) return
  busy.value = true
  try {
    if (action === 'DELETE') await api('/admin/questions/' + q.id, 'DELETE')
    else
      await api('/admin/questions/' + q.id + '/review', 'POST', {
        action,
        note: note.value,
        invalidItems: invalid.value
      })
    toast(
      { PUBLISH: '审核通过，已发布', REJECT: '已记录退回原因', DISABLE: '已停用', DELETE: '草稿已删除' }[
        action
      ]
    )
    emit('saved')
    go('list')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <section class="stack">
    <template v-if="section === 'list'">
      <div class="between wrap">
        <input
          class="grow"
          v-model.trim="query"
          aria-label="检索题目"
          placeholder="搜索题干、知识点或 #编号"
        />
        <button class="secondary" @click="generate">
          <Sparkles />
          AI 辅助编题{{ previews.length ? ' · ' + previews.length : '' }}
        </button>
        <button class="primary" @click="edit()">
          <Plus />
          手工编题
        </button>
      </div>
      <div class="wrap admin-tools">
        <select v-model="status" aria-label="题目状态">
          <option value="CURRENT">发布与草稿</option>
          <option value="">全部版本</option>
          <option v-for="s in ['DRAFT', 'PUBLISHED', 'DISABLED', 'ARCHIVED']" :key="s" :value="s">
            {{ labels[s] }}
          </option>
          <option value="STALE">资料待复核</option>
        </select>
        <select v-model="topic" aria-label="题目分类">
          <option :value="0">全部分类</option>
          <option v-for="t in app.topics" :key="t.id" :value="t.id">{{ t.name }}</option>
        </select>
        <select v-model="difficulty" aria-label="筛选难度">
          <option value="">全部难度</option>
          <option v-for="s in levels" :key="s">{{ s }}</option>
        </select>
        <span class="muted small ml">共 {{ list.length }} 条</span>
      </div>
      <div class="surface list">
        <button class="admin-record" v-for="q in list" :key="q.id" @click="inspect(q)">
          <div class="grow stack-sm">
            <div class="meta-line wrap">
              <span class="tag" :class="{ green: q.state === 'PUBLISHED', amber: q.state === 'DRAFT' }">
                {{ labels[q.state] }}
              </span>
              #{{ q.id }} · v{{ q.revision }} · {{ app.topicName(q.topicId) }} · {{ q.concept }} ·
              {{ q.difficulty }}
              <span class="tag amber" v-if="stale(q)">资料已变更，待复核</span>
            </div>
            <h4>{{ q.prompt }}</h4>
          </div>
          <span class="link">
            {{ q.state === 'DRAFT' ? '审核' : '查看' }}
            <ArrowRight />
          </span>
        </button>
        <p v-if="!list.length" class="empty">没有符合筛选条件的题目。</p>
      </div>
    </template>
    <template v-if="section === 'generate'">
      <button class="link" @click="go('list')">
        <ArrowLeft />
        返回题目列表
      </button>
      <form class="surface stack" @submit.prevent="create()">
        <h3>从已确认的资料生成草稿</h3>
        <div class="notice" v-if="!candidates.length">请先前往参考资料页，确认一份有权使用的材料。</div>
        <label>
          资料版本
          <select v-model="form.materialId" @change="choose(form.materialId)" required>
            <option v-for="m in candidates" :key="m.id" :value="m.id">{{ m.title }} v{{ m.revision }}</option>
          </select>
        </label>
        <label>
          出题片段 · {{ form.excerpt.length }} / 8000 字
          <textarea rows="7" v-model="form.excerpt" ref="selectedBody" required></textarea>
        </label>
        <div class="wrap">
          <button type="button" class="link" @mousedown.prevent @click="clip">仅保留选段</button>
          <button type="button" class="link" @click="choose(form.materialId)">恢复全文</button>
          <small class="error" v-if="form.excerpt.length > 8000">资料过长，请缩小范围。</small>
        </div>
        <div class="fields">
          <label>
            目标知识点
            <input
              v-model.trim="form.concept"
              placeholder="例如，HashMap 的键与相等性"
              required
              maxlength="80"
            />
          </label>
          <label>
            难度
            <select v-model="form.difficulty">
              <option v-for="d in levels" :key="d">{{ d }}</option>
            </select>
          </label>
          <label>
            题型
            <select v-model="form.kind">
              <option v-for="k in kinds" :key="k">{{ k }}</option>
            </select>
          </label>
          <label>
            数量
            <select v-model="form.count">
              <option v-for="n in 5" :key="n" :value="n">{{ n }} 道</option>
            </select>
          </label>
        </div>
        <small class="muted">
          只会向文本模型发送本次选段、目标设置与需要避开的候选题干。生成内容必须经人工审核，候选题刷新后不会保留，请及时保存为草稿。
        </small>
        <div class="wrap">
          <button class="primary" :disabled="busy || form.excerpt.length > 8000 || !activeMaterial">
            <Sparkles />
            {{ busy ? '正在编题…' : '生成候选题' }}
          </button>
          <span class="muted">待整理 {{ previews.length }} 道</span>
        </div>
        <div class="warning" v-if="reason">{{ reason }}</div>
      </form>
      <div class="surface stack" v-for="(p, i) in previews" :key="i">
        <div class="meta-line">{{ p.concept }} · {{ p.difficulty }} · {{ p.body.items.length }} 个评分项</div>
        <h4>{{ p.prompt }}</h4>
        <p class="muted">{{ p.body.reference }}</p>
        <div class="wrap">
          <button class="primary" :disabled="busy" @click="edit(undefined, i)">核对与保存</button>
          <button class="secondary" :disabled="busy" @click="create(i)">
            <RefreshCw />
            按当前设置重生成此题
          </button>
          <button class="icon ml" :disabled="busy" aria-label="移除候选题" @click="previews.splice(i, 1)">
            <Trash2 />
          </button>
        </div>
      </div>
    </template>
    <DraftEditor
      v-if="section === 'edit' && draft"
      :initial="draft"
      :previous="previous"
      :materials="materials"
      :questions="questions"
      @saved="saved"
      @cancel="go(fromPreview >= 0 ? 'generate' : 'list')"
    />
    <template v-if="section === 'review' && selection">
      <div class="between wrap">
        <button class="link" @click="go('list')">
          <ArrowLeft />
          题目列表
        </button>
        <div class="wrap">
          <button class="secondary" @click="edit(selection)">
            <Pencil />
            {{ selection.state === 'DRAFT' ? '编辑草稿' : '新建修订版' }}
          </button>
          <button class="danger" v-if="selection.state === 'DRAFT'" @click="review('DELETE')">
            <Trash2 />
            删除草稿
          </button>
        </div>
      </div>
      <div class="surface stack">
        <div class="wrap meta-line">
          <span class="tag">{{ labels[selection.state] }}</span>
          #{{ selection.id }} · v{{ selection.revision }} · {{ selection.concept }} ·
          {{ selection.difficulty }}
        </div>
        <h3>{{ selection.prompt }}</h3>
        <pre>{{ selection.body.reference }}</pre>
        <p class="muted">提示 · {{ selection.body.hint }}</p>
        <p class="muted">题目来源 · {{ selection.body.origin }}</p>
        <p class="notice" v-if="selection.reviewNote">{{ selection.reviewNote }}</p>
        <p class="warning" v-if="stale(selection)">关联资料已更新或撤回，请修订并复核题目。</p>
      </div>
      <div class="surface stack">
        <h3>评分细则 · {{ total }} 分</h3>
        <div v-for="(it, i) in selection.body.items" :key="i" class="notice stack-sm">
          <h4>{{ i + 1 }}. {{ it.point }}（{{ it.max }} 分）</h4>
          <p>{{ it.grading }}</p>
          <p>典型错误 · {{ it.mistake }}</p>
          <p>遗漏追问 · {{ it.followUp }}</p>
          <p>错误澄清 · {{ it.clarify }}</p>
          <details>
            <summary>
              核对评分依据 · {{ refs(selection)[i]?.title }} v{{ refs(selection)[i]?.revision }}
            </summary>
            <pre>{{ refs(selection)[i]?.state === 'WITHDRAWN' ? '资料已撤回' : it.quote }}</pre>
            <a
              class="link"
              v-if="refs(selection)[i]?.url"
              :href="refs(selection)[i]?.url"
              target="_blank"
              rel="noopener noreferrer"
            >
              核对来源文章
            </a>
          </details>
        </div>
      </div>
      <TrialPanel v-if="!stale(selection)" :question="selection" />
      <div v-if="selection.state === 'DRAFT'" class="surface stack">
        <h3>审核发布</h3>
        <p v-if="selection.body.trials.length !== 3" class="warning">请先编辑草稿，补全三类人工标注样例。</p>
        <label class="row">
          <input type="checkbox" v-model="approved" />
          已核对资料依据、评分细则、三类试评结果及追问目标
        </label>
        <label>
          审核意见
          <textarea v-model.trim="note" maxlength="500" placeholder="退回时需要说明原因"></textarea>
        </label>
        <div class="wrap">
          <button class="secondary" :disabled="busy || !note" @click="review('REJECT')">退回修改</button>
          <button
            class="primary"
            :disabled="busy || !approved || selection.body.trials.length !== 3 || stale(selection)"
            @click="review('PUBLISH')"
          >
            <Check />
            审核并发布
          </button>
        </div>
      </div>
      <details v-else-if="selection.state === 'PUBLISHED'" class="surface">
        <summary>停用与纠错</summary>
        <p class="muted">
          确认为技术错误的评分项请勾选。进行中的场次将不再计入该项，已结束的报告保留原分并附说明。
        </p>
        <label class="row" v-for="(it, i) in selection.body.items" :key="i">
          <input type="checkbox" v-model="invalid" :value="i" />
          {{ it.point }}
        </label>
        <textarea v-model.trim="note" maxlength="500" placeholder="填写停用或纠错原因"></textarea>
        <button class="danger" :disabled="!note || busy" @click="review('DISABLE')">
          <Ban />
          确认停用
        </button>
      </details>
    </template>
  </section>
</template>
