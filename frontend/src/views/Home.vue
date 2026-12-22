<script setup lang="ts">
import { computed } from 'vue'
import {
  ArrowRight,
  AudioLines,
  Braces,
  Database,
  Network,
  Boxes,
  Clock3,
  ListChecks,
  ChartNoAxesColumn,
  ChevronRight
} from '@lucide/vue'
import { useApp } from '../store'

const app = useApp()
const icons = [Braces, Database, Network]
const featured = computed(() =>
  app.topics
    .map((t) => {
      const qs = app.questions.filter((q) => q.topicId === t.id)
      const done = qs.filter((q) => app.status(q.family)?.attempts).length
      return { ...t, total: qs.length, done }
    })
    .filter((t) => t.total)
    .slice(0, 3)
)
const count = computed(() =>
  Math.min(
    5,
    app.questions.filter((q) =>
      app.topics
        .find((t) => t.id === q.topicId)
        ?.directions.split(',')
        .includes('Java 后端')
    ).length
  )
)
</script>

<template>
  <div class="home">
    <section class="hero">
      <div class="orb">
        <img src="../assets/aurora.svg" fetchpriority="high" alt="" />
      </div>
      <div class="hero-copy">
        <div class="kicker">
          <i></i>
          AI 语音面试
        </div>
        <h1>Java 后端面试</h1>
        <div class="facts">
          <span>
            <ChartNoAxesColumn />
            综合难度
          </span>
          <i></i>
          <span>
            <ListChecks />
            {{ count }} 道主问题
          </span>
          <i></i>
          <span>
            <Clock3 />
            约 {{ count * 3 }} 分钟
          </span>
        </div>
        <RouterLink to="/interview" class="primary start-interview">
          <AudioLines />
          进入语音面试
          <ArrowRight :size="18" />
        </RouterLink>
      </div>
    </section>
    <section class="practice-section">
      <div class="between">
        <h2>专项练习</h2>
        <RouterLink to="/practice" class="more">
          查看题库
          <ArrowRight :size="17" />
        </RouterLink>
      </div>
      <div class="topic-tiles">
        <RouterLink
          v-for="(topic, i) in featured"
          :key="topic.id"
          :to="'/practice?topic=' + topic.id"
          class="topic-card"
          :class="'tint-' + i"
        >
          <div class="row">
            <span class="topic-icon"><component :is="icons[i] || Boxes" /></span>
            <h3>{{ topic.name }}</h3>
            <ChevronRight class="arrow" />
          </div>
          <div class="tile-progress">
            <span>
              已练
              <b>{{ topic.done }}</b>
              / {{ topic.total }} 题
            </span>
            <span>{{ Math.round((topic.done / topic.total) * 100) }}%</span>
          </div>
          <div class="bar"><div :style="{ width: (topic.done / topic.total) * 100 + '%' }"></div></div>
        </RouterLink>
      </div>
      <div class="empty" v-if="!featured.length && !app.problem">还没有已发布的题目</div>
    </section>
  </div>
</template>
