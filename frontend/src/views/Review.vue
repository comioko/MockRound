<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import { ArrowUpRight, Bookmark, ListChecks, BookOpen, History, ArrowRight } from '@lucide/vue'
import { useApp } from '../store'
import { api, dateLabel } from '../api'
import type { Progress, Question } from '../types'
const app = useApp()
const tabs = [
  { label: '待复习', icon: ListChecks },
  { label: '我的收藏', icon: Bookmark },
  { label: '练习记录', icon: History }
]
const history = ref<Question[]>([])
onMounted(async () => {
  history.value = await api<Question[]>('/practice/history')
})
const tab = ref(0)
const topic = ref(0)
const rows = computed(() =>
  app.progress.flatMap((s) => {
    const latest = app.questions.find((x) => x.family === s.family)
    const q = latest || (tab.value === 2 ? history.value.find((x) => x.family === s.family) : undefined)
    if (!q || (topic.value && topic.value !== q.topicId)) return []
    if (![s.review, s.favorite, s.attempts > 0][tab.value]) return []
    return [{ q, s, unavailable: !latest }]
  })
)
async function remove(id: number) {
  app.progress = await api<Progress[]>('/progress/' + id, 'PUT', {
    field: tab.value ? 'favorite' : 'review',
    value: false
  })
}
</script>

<template>
  <section class="page stack">
    <div class="between">
      <h1>我的复习</h1>
      <RouterLink class="link" to="/practice">
        去练习
        <ArrowRight />
      </RouterLink>
    </div>
    <div class="between wrap">
      <div class="chips wrap" style="margin: 0">
        <button
          class="row"
          v-for="(t, i) in tabs"
          :key="t.label"
          :class="{ active: tab === i }"
          @click="tab = i"
        >
          <component :is="t.icon" :size="16" />
          {{ t.label }}
        </button>
      </div>
      <select v-model="topic" aria-label="分类">
        <option :value="0">全部分类</option>
        <option v-for="t in app.topics" :key="t.id" :value="t.id">{{ t.name }}</option>
      </select>
    </div>
    <div class="surface list">
      <div class="question-row" v-for="{ q, s, unavailable } in rows" :key="q.id">
        <RouterLink :to="'/practice/' + q.id + (tab === 2 ? '?history=1' : '')" class="grow">
          <div class="meta-line wrap">
            <span class="tag">{{ app.topicName(q.topicId) }}</span>
            {{ q.concept }}
            <span v-if="unavailable" class="tag amber">已停用 · 仅回看</span>
            <span v-if="s.lastAt">已练 {{ s.attempts }} 次 · {{ dateLabel(s.lastAt) }}</span>
            <span v-if="s.originInterview" class="accent">来自面试 #{{ s.originInterview }}</span>
            <span v-if="s.mastery === 'MASTERED'" class="done">已掌握</span>
          </div>
          <h3>{{ q.prompt }}</h3>
        </RouterLink>
        <button v-if="tab !== 2" class="more" @click="remove(q.id)">移出</button>
        <RouterLink class="link" :to="'/practice/' + q.id + (tab === 2 ? '?history=1' : '')">
          {{ tab === 2 ? '回看' : '练习' }}
          <ArrowUpRight />
        </RouterLink>
      </div>
      <div v-if="!rows.length" class="empty">
        <BookOpen />
        {{
          [
            '暂无待复习题目，练习或面试结束后可以添加。',
            '暂无收藏，点击题目右上角的收藏按钮即可加入。',
            '完成练习后，回答和评分会保存在这里。'
          ][tab]
        }}
        <RouterLink class="secondary" to="/practice">浏览题库</RouterLink>
      </div>
    </div>
  </section>
</template>
