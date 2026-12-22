<script setup lang="ts">
import { ArrowRight, RotateCcw } from '@lucide/vue'
import type { Entry } from '../interviews'
import GradeView from './GradeView.vue'
import Rehearsals from './Rehearsals.vue'
defineProps<{ entry: Entry; last: boolean; busy: boolean }>()
const emit = defineEmits<{ send: [action: 'NEXT' | 'REPEAT'] }>()
</script>
<template>
  <section class="surface stack guided-feedback" aria-live="polite">
    <div class="between wrap">
      <h2>本题反馈</h2>
      <span class="tag">{{ entry.question.concept }}</span>
    </div>
    <h3>{{ entry.question.prompt }}</h3>
    <Rehearsals :entry="entry" />
    <div v-for="(a, i) in entry.answers" :key="a.roundId" class="stack-sm">
      <b class="small muted">{{ i ? '追问 ' + i + ' · ' + a.question : '你的回答' }}</b>
      <pre class="notice">{{ a.skipped ? '已跳过' : a.text }}</pre>
    </div>
    <GradeView v-if="entry.result" :result="entry.result" />
    <p v-else class="warning">本题已保存，暂时没有有效评分。可以先对照参考解析，结束后在报告中重试评价。</p>
    <div v-if="entry.explanation" class="stack-sm">
      <h3>参考解析</h3>
      <pre>{{ entry.explanation.reference }}</pre>
    </div>
    <div class="wrap between">
      <button
        class="secondary"
        :disabled="busy || entry.previous.length >= 2"
        @click="emit('send', 'REPEAT')"
      >
        <RotateCcw />
        {{ entry.previous.length >= 2 ? '已重答两次' : '重新回答' }}
      </button>
      <button class="primary" :disabled="busy" @click="emit('send', 'NEXT')">
        {{ last ? '完成辅导' : '下一题' }}
        <ArrowRight />
      </button>
    </div>
  </section>
</template>
<style scoped>
.guided-feedback {
  text-align: left;
  margin: 24px auto;
}
</style>
