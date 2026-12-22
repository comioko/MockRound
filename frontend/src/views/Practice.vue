<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ArrowUpRight, Bookmark, CheckCircle2, Search, BookOpen, X } from '@lucide/vue'
import { useApp } from '../store'

const app = useApp()
const route = useRoute()
const topic = ref(Number(route.query.topic) || 0)
const direction = ref(app.directions.find((d) => d === route.query.direction) || '')
const level = ref('')
const query = ref('')
const topics = computed(() =>
  app.topics.filter((t) => !direction.value || t.directions.split(',').includes(direction.value))
)
const rows = computed(() =>
  app.questions.filter(
    (q) =>
      topics.value.some((t) => t.id === q.topicId) &&
      (!topic.value || topic.value === q.topicId) &&
      (!level.value || level.value === q.difficulty) &&
      (q.prompt + q.concept + app.topicName(q.topicId)).toLowerCase().includes(query.value.toLowerCase())
  )
)
function clear() {
  topic.value = 0
  query.value = direction.value = level.value = ''
}
</script>

<template>
  <section class="page">
    <div class="between title-line">
      <h1>专项练习</h1>
      <div class="search input-box">
        <Search />
        <input v-model.trim="query" aria-label="搜索题目" placeholder="搜索题目或知识点" />
        <button v-if="query" class="icon" aria-label="清空" @click="query = ''"><X /></button>
      </div>
    </div>
    <div class="filters wrap">
      <select v-model="direction" aria-label="求职方向" @change="topic = 0">
        <option value="">全部方向</option>
        <option v-for="d in app.directions" :key="d">{{ d }}</option>
      </select>
      <select v-model="level" aria-label="难度">
        <option value="">全部难度</option>
        <option>基础</option>
        <option>进阶</option>
        <option>挑战</option>
      </select>
      <span class="muted ml">共 {{ rows.length }} 道题</span>
    </div>
    <div class="wrap chips">
      <button :class="{ active: !topic }" @click="topic = 0">全部</button>
      <button v-for="t in topics" :key="t.id" :class="{ active: topic === t.id }" @click="topic = t.id">
        {{ t.name }}
      </button>
    </div>
    <div class="surface list">
      <RouterLink v-for="q in rows" :key="q.id" :to="'/practice/' + q.id" class="question-row">
        <div class="grow">
          <div class="wrap meta-line">
            <span class="tag" :class="q.difficulty">{{ q.difficulty }}</span>
            <span>{{ app.topicName(q.topicId) }}</span>
            <span>·</span>
            <span>{{ q.concept }}</span>
            <span v-if="app.status(q.family)?.attempts" class="done row">
              <CheckCircle2 />
              已练 {{ app.status(q.family)?.attempts }} 次
            </span>
            <Bookmark v-if="app.status(q.family)?.favorite" class="accent" :size="16" />
          </div>
          <h3>{{ q.prompt }}</h3>
        </div>
        <ArrowUpRight class="arrow" />
      </RouterLink>
      <div class="empty" v-if="!rows.length">
        <BookOpen />
        没有符合条件的题目
        <button class="link" @click="clear">清除筛选</button>
      </div>
    </div>
  </section>
</template>
