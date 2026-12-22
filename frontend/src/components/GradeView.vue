<script setup lang="ts">
import type { Grade, Source } from '../types'
import { ArrowUpRight, BookMarked, CircleCheck, CircleHelp, MessageCircle, Sparkles } from '@lucide/vue'

defineProps<{ result: Grade }>()
const sources = (a: Source, b: Source | null) => (b ? [a, b] : [a])
</script>

<template>
  <section class="grade stack">
    <div class="between">
      <div>
        <h3>逐项评价</h3>
        <small class="muted">已评 {{ result.assessed }} / {{ result.items.length }} 项</small>
      </div>
      <strong class="score">{{ result.max ? result.score + ' / ' + result.max : '暂无可评数据' }}</strong>
    </div>
    <article v-for="m in result.items" :key="m.index" class="mark stack-sm">
      <div class="between">
        <span
          class="row small"
          :class="m.status === '已覆盖' ? 'done' : m.status === '有误' ? 'error' : 'accent'"
        >
          <CircleCheck v-if="m.status === '已覆盖'" :size="17" />
          <CircleHelp v-else :size="17" />
          {{ m.status }}
          <span class="tag" v-if="m.turn > 0">追问 {{ m.turn }} 补充</span>
        </span>
        <span class="muted">{{ m.status === '待核查' ? '暂不计分' : m.score + ' / ' + m.max }}</span>
      </div>
      <h4>{{ m.point }}</h4>
      <p v-if="m.evidence" class="evidence">
        <MessageCircle :size="16" />
        “{{ m.evidence }}”
      </p>
      <p class="muted">{{ m.reason }}</p>
      <details v-for="(s, idx) in sources(m.source, m.extra)" :key="idx">
        <summary>
          <BookMarked :size="15" />
          {{ idx ? '补充材料' : '评分依据' }} · {{ s.title }} v{{ s.revision }}
        </summary>
        <p class="notice">{{ s.withdrawn ? '资料已撤回' : s.quote }}</p>
        <a v-if="s.url" :href="s.url" target="_blank" rel="noopener noreferrer" class="link">
          核对原文
          <ArrowUpRight />
        </a>
      </details>
    </article>
    <p v-if="result.advice" class="notice">
      <span class="row accent">
        <Sparkles :size="16" />
        改进建议
      </span>
      {{ result.advice }}
    </p>
  </section>
</template>
