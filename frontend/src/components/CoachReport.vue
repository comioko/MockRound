<script setup lang="ts">
import { computed, ref } from 'vue'
import { MessageCircle, RefreshCw, ListChecks, Quote } from '@lucide/vue'
import { api } from '../api'
import { type Report } from '../interviews'
const report = defineModel<Report>({ required: true })
const coach = computed(() => report.value.background.coaching)
const feedback = computed(() => coach.value?.feedback)
const busy = ref(false)
async function retry() {
  if (busy.value) return
  busy.value = true
  try {
    report.value = await api<Report>('/interviews/' + report.value.session.id + '/coaching/retry', 'POST')
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <div class="coach-results" v-if="coach">
    <div class="surface stack">
      <div class="between wrap">
        <h2 class="row">
          <ListChecks :size="22" />
          表达反馈
        </h2>
        <span class="tag">不计技术分</span>
      </div>
      <template v-if="feedback && !feedback.selfCheck">
        <div class="stack-sm">
          <span class="accent small">回答原话</span>
          <pre class="evidence"><Quote :size="17"/>{{feedback.quote}}</pre>
        </div>
        <div class="stack-sm">
          <h3>你讲清了什么</h3>
          <p>{{ feedback.strength }}</p>
        </div>
        <div class="stack-sm">
          <h3>还需补充</h3>
          <p>{{ feedback.gap }}</p>
        </div>
        <div class="notice stack-sm">
          <b class="accent">再讲一次时</b>
          <p>{{ feedback.advice }}</p>
        </div>
      </template>
      <template v-else-if="feedback">
        <h3>自查提纲</h3>
        <p>{{ feedback.advice }}</p>
        <p class="muted small">暂时没有可核对的 AI 点评。以上为通用提纲，你的回答已保存。</p>
        <button class="secondary" @click="retry" :disabled="busy">
          <RefreshCw />
          {{ busy ? '正在请求点评…' : '重试 AI 点评' }}
        </button>
      </template>
      <p v-else class="muted">本场未提交有效回答，没有生成点评。可以重新开始陪练。</p>
    </div>
    <div class="surface stack">
      <div class="between wrap">
        <h2 class="row">
          <MessageCircle :size="20" />
          问答回看
        </h2>
        <span class="small muted">{{ report.session.followUps }} 次追问</span>
      </div>
      <details v-if="report.background.project">
        <summary>本次使用的项目背景</summary>
        <pre class="notice">{{ report.background.project }}</pre>
      </details>
      <div class="stack-sm divider-above" v-for="(a, i) in coach.answers" :key="a.roundId">
        <span class="small accent">{{ i ? '追问 ' + i : '开场问题' }}</span>
        <p class="muted small" v-if="a.trigger">针对回答「{{ a.trigger }}」</p>
        <h4>{{ a.question }}</h4>
        <pre class="notice">{{ a.skipped ? '已跳过' : a.text }}</pre>
        <small v-if="!a.skipped" class="muted">
          {{ a.inputMode === 'VOICE' ? '语音转写 · 已确认' : '文字回答' }}
        </small>
      </div>
      <p v-if="!coach.answers.length" class="muted">没有作答记录。</p>
    </div>
  </div>
</template>
<style scoped>
.coach-results {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.15fr);
  gap: 20px;
  align-items: start;
}
@media (max-width: 800px) {
  .coach-results {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
