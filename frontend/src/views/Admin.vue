<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useApp } from '../store'
import { api, dateLabel, toast } from '../api'
import type { User, Topic, Feedback } from '../types'
import type { Task, BankQuestion, Material } from '../admin/types'
import {
  BookOpen,
  LibraryBig,
  LayoutDashboard,
  MessagesSquare,
  Users,
  Activity,
  ArrowLeft,
  Plus,
  PenLine,
  RefreshCw
} from '@lucide/vue'
import Materials from '../admin/Materials.vue'
import Questions from '../admin/Questions.vue'

const app = useApp()
const nav = [
  { name: '题库概览', icon: LayoutDashboard },
  { name: '参考资料', icon: LibraryBig },
  { name: '题目与审核', icon: BookOpen },
  { name: '学生反馈', icon: MessagesSquare },
  { name: '账号管理', icon: Users },
  { name: '运行记录', icon: Activity }
]
const section = ref(0)
const questions = ref<BankQuestion[]>([])
const materials = ref<Material[]>([])
const people = ref<User[]>([])
const feedback = ref<Feedback[]>([])
const tasks = ref<Task[]>([])
const selected = ref<Topic>({ id: 0, name: '', directions: '', summary: '' })
const dialog = ref<HTMLDialogElement>()
const ready = ref(false)
const busy = ref(false)
const published = computed(() => questions.value.filter((q) => q.state === 'PUBLISHED'))
const count = (id: number, level?: string) =>
  published.value.filter((q) => q.topicId === id && (!level || q.difficulty === level)).length
const stats = computed(() => [
  ['已发布题目', published.value.length],
  ['待审核草稿', questions.value.filter((q) => q.state === 'DRAFT').length],
  ['可用资料', materials.value.filter((m) => m.state === 'ACTIVE').length],
  ['待处理反馈', feedback.value.filter((f) => !f.reply).length]
])
const createFrom = ref<{ id: number; excerpt: string }>()
async function refresh() {
  busy.value = true
  try {
    const [qs, ms, fs, us, ts] = await Promise.all([
      api<BankQuestion[]>('/admin/questions'),
      api<Material[]>('/admin/materials'),
      api<Feedback[]>('/admin/feedback'),
      api<User[]>('/admin/accounts'),
      api<Task[]>('/admin/tasks')
    ])
    questions.value = qs
    materials.value = ms
    feedback.value = fs
    people.value = us
    tasks.value = ts
    ready.value = true
    await app.refresh()
  } finally {
    busy.value = false
  }
}
function change(index: number) {
  section.value = index
  if (index === 5) void refresh()
}
function edit(t?: Topic) {
  selected.value = t ? { ...t } : { id: 0, name: '', directions: 'Java 后端', summary: '' }
  dialog.value?.showModal()
}
async function saveTopic() {
  await api('/admin/topics', 'POST', selected.value)
  dialog.value?.close()
  toast('分类已保存')
  await refresh()
}
async function toggle(u: User) {
  if (!window.confirm((u.enabled ? '停用' : '重新启用') + '账号 ' + u.username + '？')) return
  await api('/admin/accounts/' + u.id, 'PUT', { enabled: !u.enabled })
  await refresh()
}
async function reply(f: Feedback) {
  if (!f.reply.trim()) return
  await api('/admin/feedback/' + f.id, 'PUT', { message: f.reply })
  toast('已回复学生')
  await refresh()
}
function compose(id: number, excerpt: string) {
  createFrom.value = { id, excerpt }
  section.value = 2
}
onMounted(refresh)
</script>

<template>
  <div class="admin-layout">
    <aside class="admin-nav">
      <p>内容管理</p>
      <button v-for="(s, i) in nav" :key="s.name" :class="{ active: section === i }" @click="change(i)">
        <component :is="s.icon" />
        {{ s.name }}
      </button>
      <RouterLink to="/">
        <ArrowLeft />
        学生端
      </RouterLink>
    </aside>
    <section class="stack admin-main">
      <div class="between">
        <h1>{{ nav[section].name }}</h1>
        <button class="secondary" :disabled="busy" @click="refresh">
          <RefreshCw />
          刷新
        </button>
      </div>
      <div class="empty" v-if="!ready">加载题库中…</div>
      <template v-else>
        <template v-if="section === 0">
          <div class="stat-cards">
            <button
              v-for="([name, n], i) in stats"
              :key="name"
              class="surface stack-sm"
              @click="change([2, 2, 1, 3][i])"
            >
              <span class="muted">{{ name }}</span>
              <strong>{{ n }}</strong>
            </button>
          </div>
          <div class="surface stack">
            <div class="between wrap">
              <h3>求职方向与知识分类</h3>
              <button class="primary" @click="edit()">
                <Plus />
                新增分类
              </button>
            </div>
            <div class="table-scroll">
              <table>
                <thead>
                  <tr>
                    <th>知识分类</th>
                    <th>适用方向</th>
                    <th>基础</th>
                    <th>进阶</th>
                    <th>挑战</th>
                    <th>可用题数</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="t in app.topics" :key="t.id">
                    <td>
                      <b>{{ t.name }}</b>
                      <br />
                      <small class="muted">{{ t.summary }}</small>
                    </td>
                    <td>{{ t.directions.split(',').join('、') }}</td>
                    <td v-for="level in ['基础', '进阶', '挑战']" :key="level">{{ count(t.id, level) }}</td>
                    <td>
                      <span class="tag">{{ count(t.id) }}</span>
                    </td>
                    <td>
                      <button class="link" @click="edit(t)">
                        <PenLine />
                        编辑
                      </button>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
          <div class="notice muted">
            题目发布后，学生可按所属分类及求职方向练习或面试。修改分类的适用方向，会同步影响后续组题。
          </div>
        </template>
        <Materials
          v-show="section === 1"
          :materials="materials"
          :questions="questions"
          @saved="refresh"
          @compose="compose"
        />
        <Questions
          v-show="section === 2"
          :materials="materials"
          :questions="questions"
          :source="createFrom"
          @saved="refresh"
        />
        <template v-if="section === 3">
          <div class="empty surface" v-if="!feedback.length">尚无题目反馈。</div>
          <form class="surface stack-sm" v-for="f in feedback" :key="f.id" @submit.prevent="reply(f)">
            <div class="between wrap">
              <h4>题目 #{{ f.questionId }} · {{ questions.find((q) => q.id === f.questionId)?.concept }}</h4>
              <small>{{ dateLabel(f.createdAt) }}</small>
            </div>
            <p class="muted">{{ questions.find((q) => q.id === f.questionId)?.prompt }}</p>
            <p class="notice">{{ f.message }}</p>
            <textarea
              v-model="f.reply"
              required
              maxlength="500"
              placeholder="记录核查结果并回复学生"
            ></textarea>
            <div><button class="primary">保存回复</button></div>
          </form>
        </template>
        <div class="surface table-scroll" v-if="section === 4">
          <table>
            <thead>
              <tr>
                <th>账号</th>
                <th>昵称</th>
                <th>角色</th>
                <th>状态</th>
                <th>管理</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="u in people" :key="u.id">
                <td>{{ u.username }}</td>
                <td>{{ u.displayName }}</td>
                <td>{{ u.role === 'ADMIN' ? '管理员' : '学生' }}</td>
                <td>{{ u.enabled ? '正常' : '已停用' }}</td>
                <td>
                  <button v-if="u.role === 'STUDENT'" class="link" @click="toggle(u)">
                    {{ u.enabled ? '停用' : '启用' }}
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="surface table-scroll" v-if="section === 5">
          <table>
            <thead>
              <tr>
                <th>编号</th>
                <th>任务类型</th>
                <th>运行结果</th>
                <th>耗时</th>
                <th>记录时间</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="t in tasks" :key="t.id">
                <td>#{{ t.id }}</td>
                <td>{{ t.task }}</td>
                <td>
                  <span class="tag" :class="t.outcome === '成功' ? 'green' : 'amber'">{{ t.outcome }}</span>
                </td>
                <td>{{ t.elapsedMs }} ms</td>
                <td>{{ dateLabel(t.createdAt) }}</td>
              </tr>
            </tbody>
          </table>
          <p v-if="!tasks.length" class="empty">暂无任务记录</p>
        </div>
      </template>
      <dialog class="surface" ref="dialog">
        <form class="stack" @submit.prevent="saveTopic">
          <h3>{{ selected.id ? '编辑' : '新增' }}知识分类</h3>
          <label>
            名称
            <input v-model.trim="selected.name" required maxlength="48" />
          </label>
          <label>
            适用方向（用逗号分隔）
            <input v-model.trim="selected.directions" required maxlength="300" />
          </label>
          <label>
            考查内容
            <input v-model.trim="selected.summary" required maxlength="200" />
          </label>
          <div class="row">
            <button class="secondary" type="button" @click="dialog?.close()">取消</button>
            <button class="primary">保存分类</button>
          </div>
        </form>
      </dialog>
    </section>
  </div>
</template>
