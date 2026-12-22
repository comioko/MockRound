<script setup lang="ts">
import { computed, ref } from 'vue'
import { ArrowRight, ChevronDown, Target } from '@lucide/vue'
import type { Entry } from '../interviews'
import { studyPlan, nextPractice, type Category } from '../review'
import { useApp } from '../store'
const props = defineProps<{ entries: Entry[]; busy: boolean }>()
const emit = defineEmits<{ select: [index: number]; practice: [index: number] }>()
const app = useApp()
const plan = computed(() => studyPlan(props.entries))
const selected = ref<Category>()
const details = computed(() => plan.value.buckets.find((g) => g.key === selected.value))
const suggested = computed(() => {
  const focus = plan.value.focus
  if (!focus) return null
  const entry = props.entries[focus.entry]
  const next = nextPractice(entry, app.questions)
  const reason =
    focus.category === 'weak'
      ? focus.mark.status
      : focus.category === 'later'
        ? '追问后补齐'
        : entry.usedHint
          ? '已查看提示'
          : '已重答'
  const tip =
    focus.category === 'weak'
      ? focus.mark.reason
      : focus.category === 'later'
        ? '试着不等面试官追问，主动说清这一点。'
        : '换个场景，不看提示再试一次。'
  return { focus, entry, next, reason, tip }
})
</script>
<template>
  <section v-if="plan.points.length" class="surface stack review-highlights">
    <div class="between wrap">
      <h3>回答要点复盘</h3>
      <small class="muted">按本题最后一次作答统计 · 已评 {{ plan.points.length }} 项</small>
    </div>
    <div class="coverage-row">
      <button
        v-for="group in plan.buckets"
        :key="group.key"
        :class="['coverage-group', group.key]"
        :disabled="!group.items.length"
        :aria-expanded="selected === group.key"
        @click="selected = selected === group.key ? undefined : group.key"
      >
        <span>{{ group.name }}</span>
        <strong>
          {{ group.items.length }}
          <small>项</small>
        </strong>
        <ChevronDown :size="16" v-if="group.items.length" />
      </button>
    </div>
    <div v-if="details?.items.length" class="stack-sm">
      <button
        v-for="item in details.items"
        :key="item.entry + '-' + item.mark.index"
        class="point-line"
        @click="emit('select', item.entry)"
      >
        <span class="tag">第 {{ item.entry + 1 }} 题</span>
        <span class="grow">{{ item.mark.point }}</span>
        <ArrowRight :size="16" />
      </button>
      <small v-if="details.key === 'uncertain'" class="muted">
        缺少可比的初答评价，无法确定是否在追问时才补齐。可查看逐项原文。
      </small>
    </div>
    <div class="review-suggestion" v-if="suggested">
      <div class="stack-sm grow">
        <div class="wrap">
          <b class="row">
            <Target class="accent" :size="19" />
            优先练习 · {{ suggested.entry.question.concept }}
          </b>
          <span class="tag">{{ suggested.reason }}</span>
        </div>
        <p>{{ suggested.focus.mark.point }}</p>
        <p class="muted small">{{ suggested.tip }}</p>
        <button class="link" @click="emit('select', suggested.focus.entry)">
          回看第 {{ suggested.focus.entry + 1 }} 题的回答
          <ArrowRight />
        </button>
      </div>
      <button
        v-if="suggested.next"
        class="primary"
        :disabled="busy"
        @click="emit('practice', suggested.focus.entry)"
      >
        {{ suggested.next.family === suggested.entry.question.family ? '重答原题' : '换一道练习' }}
        <ArrowRight />
      </button>
      <p v-else class="muted small">该考点暂无在用题目</p>
    </div>
    <p class="small muted" v-else-if="plan.buckets.every((g) => g.key === 'first' || !g.items.length)">
      已评要点都在初答时覆盖。可以换一个场景，检验能否独立应用。
    </p>
  </section>
</template>
<style scoped>
.coverage-row {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(155px, 100%), 1fr));
  gap: 12px;
}
.coverage-group {
  --t: var(--accent);
  color: var(--t);
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 14px 16px;
  border-radius: 13px;
  background: color-mix(in srgb, var(--t) 8%, transparent);
  text-align: left;
}
.coverage-group.later {
  --t: #c7b4ff;
}
.sky .coverage-group.later {
  --t: #6646cd;
}
.coverage-group.weak {
  --t: var(--warning);
}
.coverage-group.uncertain {
  --t: var(--muted);
}
.coverage-group strong {
  font-size: 21px;
  margin-left: auto;
}
.coverage-group small {
  font-size: 13px;
  font-weight: 450;
}
.coverage-group[aria-expanded='true'],
.coverage-group:enabled:hover {
  box-shadow: inset 0 0 0 1px currentColor;
}
.coverage-group[aria-expanded='true'] svg {
  transform: rotate(180deg);
}
.coverage-group:disabled {
  opacity: 0.77;
  cursor: default;
}
.point-line {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px;
  text-align: left;
  font-size: 14px;
  overflow-wrap: anywhere;
}
.point-line:hover {
  color: var(--accent);
}
.review-suggestion {
  border-top: 1px solid var(--line);
  display: flex;
  align-items: center;
  gap: 18px;
  padding-top: 16px;
}
@media (max-width: 800px) {
  .review-suggestion {
    align-items: stretch;
    flex-direction: column;
  }
  .coverage-row {
    grid-template-columns: 1fr;
    gap: 7px;
  }
  .coverage-group {
    padding: 8px 12px;
  }
}
</style>
