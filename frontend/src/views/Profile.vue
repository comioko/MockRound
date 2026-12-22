<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { FileText, Trash2, Save, Upload } from '@lucide/vue'
import { useApp } from '../store'
import { api, toast, dateLabel } from '../api'
import type { Profile, Card } from '../interviews'
import type { User, Feedback } from '../types'
const app = useApp()
const name = ref(app.user?.displayName || '')
const data = ref<Profile>({ title: '', content: '' })
const snapshots = ref<Card[]>([])
const feedback = ref<Feedback[]>([])
const clear = ref(false)
const dialog = ref<HTMLDialogElement>()
const extracting = ref(false)
const note = ref('')
async function load() {
  data.value = await api<Profile>('/profile')
  snapshots.value = (await api<Card[]>('/interviews')).filter((x) => x.hasProject)
  feedback.value = await api<Feedback[]>('/feedback')
}
async function rename() {
  app.user = await api<User>('/auth/me', 'PUT', { displayName: name.value })
  toast('昵称已更新')
}
async function upload(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  input.value = ''
  if (data.value.content && !window.confirm('用提取结果替换当前编辑区的文字？已保存的经历不会自动更改。'))
    return
  extracting.value = true
  try {
    const form = new FormData()
    form.append('file', file)
    const r = await api<{ text: string; truncated: boolean }>('/profile/extract', 'POST', form)
    data.value.content = r.text
    note.value = (r.truncated ? '只提取了前 4000 字。' : '') + '请核对提取结果并删除个人信息，然后保存。'
  } finally {
    extracting.value = false
  }
}
async function save() {
  data.value = await api<Profile>('/profile', 'PUT', data.value)
  note.value = ''
  toast('项目经历已保存，面试前可按需载入')
}
async function remove() {
  await api('/profile?clearSnapshots=' + clear.value, 'DELETE')
  await load()
  toast('已清理选定内容')
}
onMounted(load)
</script>
<template>
  <section class="page narrow stack">
    <h1>个人设置</h1>
    <form class="surface stack" @submit.prevent="rename">
      <div class="between">
        <h3>账号与昵称</h3>
        <span class="tag">{{ app.user?.username }} · {{ app.isAdmin ? '管理员' : '学生' }}</span>
      </div>
      <div class="wrap">
        <input class="grow" aria-label="昵称" v-model.trim="name" maxlength="32" required />
        <button class="secondary">更新昵称</button>
      </div>
    </form>
    <form class="surface stack" @submit.prevent="save">
      <div class="between wrap">
        <h3 class="row">
          <FileText />
          简历与项目
        </h3>
        <label class="secondary file-control">
          <Upload />
          {{ extracting ? '正在提取…' : '从 PDF 提取文字' }}
          <input type="file" accept="application/pdf" @change="upload" :disabled="extracting" />
        </label>
      </div>
      <small class="muted">
        可自行填写项目或导入可选中文字的 PDF，最多 12 页、5
        MB。原文件不会保存。仅在面试前主动载入并确认后，所选经历才会发给文本模型。
      </small>
      <label>
        项目名称
        <input v-model.trim="data.title" maxlength="80" required placeholder="例如，校园活动预约平台" />
      </label>
      <label>
        技术栈、项目内容与个人职责
        <textarea
          v-model="data.content"
          required
          rows="7"
          maxlength="4000"
          placeholder="请删除姓名、联系方式和其他敏感信息"
        ></textarea>
      </label>
      <div v-if="note" class="notice">{{ note }}</div>
      <div class="between">
        <button type="button" class="danger" @click="dialog?.showModal()">
          <Trash2 />
          删除经历
        </button>
        <button class="primary" :disabled="extracting || !data.content.trim()">
          <Save />
          确认保存
        </button>
      </div>
    </form>
    <div class="surface stack-sm">
      <h3>我的题目反馈</h3>
      <p v-if="!feedback.length" class="muted">你可以在答题后或面试报告中提交疑问。</p>
      <div class="notice stack-sm" v-for="f in feedback" :key="f.id">
        <small class="muted">题目 #{{ f.questionId }} · {{ dateLabel(f.createdAt) }}</small>
        <p>{{ f.message }}</p>
        <p class="accent">{{ f.reply || '等待处理' }}</p>
      </div>
    </div>
    <dialog ref="dialog" class="surface">
      <form method="dialog" class="stack">
        <h3>删除已保存的项目经历？</h3>
        <p class="muted">
          保存项目快照的面试为
          {{ snapshots.map((x) => '#' + x.id).join('、') || '无' }}。默认保留历史快照和相关问答。
        </p>
        <label v-if="snapshots.length" class="row">
          <input type="checkbox" v-model="clear" />
          清除上述场次的项目快照、自我介绍和项目问答。含项目快照的独立陪练将整场删除，技术面试的技术回答仍保留。
        </label>
        <div class="row">
          <button class="secondary">取消</button>
          <button class="danger" @click="remove">确认删除</button>
        </div>
      </form>
    </dialog>
  </section>
</template>
