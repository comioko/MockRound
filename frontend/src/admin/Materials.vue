<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue'
import { Plus, Link2, ArrowLeft, Pencil, Sparkles, Check, Ban } from '@lucide/vue'
import { api, toast, RequestError } from '../api'
import { useApp } from '../store'
import { labels, type Material, type BankQuestion } from './types'
const app = useApp()
const props = defineProps<{ materials: Material[]; questions: BankQuestion[] }>()
const emit = defineEmits<{ saved: []; compose: [id: number, excerpt: string] }>()
const filter = ref('')
const topic = ref(0)
const state = ref('ACTIVE')
const form = reactive({ previous: 0, title: '', url: '', notes: '', content: '', topicId: 0 })
const page = ref<'list' | 'view' | 'edit'>('list')
const selected = ref<Material>()
const loading = ref(false)
const tip = ref('')
const body = ref<HTMLTextAreaElement>()
const excerpt = ref('')
const list = computed(() =>
  props.materials.filter(
    (m) =>
      (!topic.value || topic.value === m.topicId) &&
      (!state.value || m.state === state.value) &&
      (m.title + m.notes + m.content).toLowerCase().includes(filter.value.toLowerCase())
  )
)
const refs = computed(() =>
  props.questions.filter((q) => q.body.items.some((i) => i.materialId === selected.value?.id))
)
function inspect(m: Material) {
  selected.value = m
  excerpt.value = ''
  page.value = 'view'
  nextTick(() => window.scrollTo(0, 0))
}
function edit(m?: Material) {
  Object.assign(form, {
    previous: m?.id || 0,
    title: m?.title || '',
    url: m?.url || '',
    notes: m?.notes || '',
    content: m?.content || '',
    topicId: m?.topicId || topic.value || app.topics[0]?.id || 0
  })
  tip.value = ''
  page.value = 'edit'
}
async function preview() {
  if (!form.url || loading.value) return
  if (form.content && !window.confirm('提取成功后会替换编辑区的正文和标题，继续吗？')) return
  loading.value = true
  tip.value = ''
  try {
    const r = await api<{ title: string; content: string; truncated: boolean }>(
      '/admin/materials/preview',
      'POST',
      { url: form.url }
    )
    form.content = r.content
    form.title = r.title
    tip.value =
      (r.truncated ? '正文已截取前 60000 字。' : '') + '请核对代码、关键条件与授权范围，删去无关段落。'
  } catch (e) {
    tip.value = e instanceof RequestError ? e.message : '预览失败，请粘贴正文。'
  } finally {
    loading.value = false
  }
}
async function save() {
  if (loading.value) return
  loading.value = true
  try {
    const m = await api<Material>('/admin/materials', 'POST', form)
    emit('saved')
    inspect(m)
    toast('资料已确认，检索时会按当前版本分段')
  } finally {
    loading.value = false
  }
}
async function withdraw(m: Material) {
  if (!window.confirm('撤回后该版本停止用于出题与检索，依赖它的在用题将停用，相关报告不再展示引文。继续吗？'))
    return
  await api('/admin/materials/' + m.id + '/withdraw', 'POST')
  emit('saved')
  page.value = 'list'
  toast('资料已撤回')
}
function selection() {
  const el = body.value
  excerpt.value = el?.value.slice(el.selectionStart, el.selectionEnd).trim() || ''
}
</script>
<template>
  <section class="stack">
    <template v-if="page === 'list'">
      <div class="wrap admin-tools">
        <input v-model.trim="filter" placeholder="检索标题或正文" aria-label="检索资料" />
        <select aria-label="资料分类" v-model="topic">
          <option :value="0">全部分类</option>
          <option v-for="t in app.topics" :value="t.id" :key="t.id">{{ t.name }}</option>
        </select>
        <select v-model="state" aria-label="资料状态">
          <option value="">全部状态</option>
          <option v-for="s in ['ACTIVE', 'ARCHIVED', 'WITHDRAWN']" :value="s" :key="s">
            {{ labels[s] }}
          </option>
        </select>
        <button class="primary ml" @click="edit()">
          <Plus />
          录入资料
        </button>
      </div>
      <div class="surface list">
        <button class="admin-record" v-for="m in list" :key="m.id" @click="inspect(m)">
          <div class="grow stack-sm">
            <h4>{{ m.title }}</h4>
            <div class="wrap meta-line">
              {{ app.topicName(m.topicId) }} · v{{ m.revision }} · {{ m.content.length }} 字
              <span v-if="m.state === 'ACTIVE'" class="tag green">检索可用</span>
              <span v-else class="tag">{{ labels[m.state] }}</span>
            </div>
          </div>
          <span class="link">查看资料</span>
        </button>
        <div v-if="!list.length" class="empty">没有匹配的资料。</div>
      </div>
    </template>
    <template v-else>
      <button class="link" @click="page = 'list'">
        <ArrowLeft />
        返回资料列表
      </button>
      <form v-if="page === 'edit'" class="surface stack" @submit.prevent="save">
        <h3>{{ form.previous ? '新建资料版本' : '录入参考资料' }}</h3>
        <div v-if="form.previous" class="warning">
          保存后关联旧版的题目将提示复核，请在题目管理里更新评分依据。
        </div>
        <div class="wrap">
          <input
            class="grow"
            aria-label="资料链接"
            type="url"
            placeholder="选填，公开文章 HTTPS 链接"
            maxlength="1000"
            v-model.trim="form.url"
          />
          <button class="secondary" type="button" :disabled="loading || !form.url" @click="preview">
            <Link2 />
            {{ loading ? '处理中…' : '提取正文' }}
          </button>
        </div>
        <small class="muted">
          支持 JavaGuide、小林 coding、Oracle Java、Spring、MySQL、Redis 和 RFC
          的部分公开文章。其他来源可保留链接并粘贴有权使用的文字。
        </small>
        <div class="notice" v-if="tip">{{ tip }}</div>
        <label>
          资料标题
          <input v-model.trim="form.title" maxlength="180" required placeholder="输入资料标题" />
        </label>
        <div class="fields">
          <label>
            所属分类
            <select v-model="form.topicId">
              <option v-for="t in app.topics" :key="t.id" :value="t.id">{{ t.name }}</option>
            </select>
          </label>
          <label>
            版本与使用说明
            <input
              required
              maxlength="300"
              placeholder="如，自编材料 · 适用于 Java 21"
              v-model.trim="form.notes"
            />
          </label>
        </div>
        <label>
          可编辑正文 · {{ form.content.length }} / 60000 字
          <textarea
            rows="14"
            maxlength="60000"
            v-model="form.content"
            required
            placeholder="粘贴正文，或利用上方链接提取后进行核对"
          ></textarea>
        </label>
        <div>
          <button class="primary" :disabled="loading || !form.content.trim()">
            <Check />
            确认并保存资料
          </button>
        </div>
      </form>
      <div v-else-if="selected" class="surface stack">
        <div class="between wrap">
          <h3>{{ selected.title }}</h3>
          <span class="tag">v{{ selected.revision }} · {{ labels[selected.state] }}</span>
        </div>
        <p class="muted">{{ app.topicName(selected.topicId) }} · {{ selected.notes }}</p>
        <a v-if="selected.url" class="link" target="_blank" rel="noopener noreferrer" :href="selected.url">
          打开来源文章
        </a>
        <p v-if="selected.state === 'ACTIVE'" class="notice">
          在下方选择连续文字即可按选段编题。未选段时使用全文，每次最多 8000 字。
        </p>
        <textarea
          v-if="selected.state !== 'WITHDRAWN'"
          aria-label="选择编题片段"
          readonly
          rows="11"
          :value="selected.content"
          ref="body"
          @select="selection"
          @keyup="selection"
          @mouseup="selection"
        ></textarea>
        <div class="wrap" v-if="selected.state === 'ACTIVE'">
          <button
            class="primary"
            :disabled="(excerpt || selected.content).length > 8000"
            @click="emit('compose', selected.id, excerpt || selected.content)"
          >
            <Sparkles />
            用{{ excerpt ? '选段' : '全文' }}编题 · {{ (excerpt || selected.content).length }} 字
          </button>
          <button class="secondary" @click="edit(selected)">
            <Pencil />
            更新版本
          </button>
        </div>
        <h4>关联题目 · {{ refs.length }}</h4>
        <p v-for="q in refs" :key="q.id" class="muted small">
          #{{ q.id }} · {{ labels[q.state] }} · {{ q.prompt }}
        </p>
        <div>
          <button class="danger" v-if="selected.state !== 'WITHDRAWN'" @click="withdraw(selected)">
            <Ban />
            撤回该版本
          </button>
        </div>
      </div>
    </template>
  </section>
</template>
