<script setup lang="ts">
import type { Entry } from '../interviews'
defineProps<{ entry: Entry }>()
</script>
<template>
  <div v-if="entry.usedHint || entry.previous?.length" class="stack-sm">
    <div class="wrap">
      <span v-if="entry.usedHint" class="tag amber">本次已查看提示</span>
      <span v-if="entry.previous?.length" class="tag">
        已重答 {{ entry.previous.length }} 次 · 仅统计最后一次
      </span>
    </div>
    <details v-for="(attempt, index) in entry.previous" :key="index" class="notice">
      <summary>
        第 {{ index + 1 }} 次回答 ·
        {{ attempt.result?.max ? attempt.result.score + ' / ' + attempt.result.max + ' 分' : '暂无可评数据'
        }}{{ attempt.usedHint ? ' · 已用提示' : '' }}
      </summary>
      <div v-for="turn in attempt.answers" :key="turn.roundId">
        <p class="muted">{{ turn.question }}</p>
        <pre>{{ turn.skipped ? '已跳过' : turn.text }}</pre>
      </div>
      <template v-if="attempt.result">
        <div v-for="mark in attempt.result.items" :key="mark.index" class="stack-sm divider-above">
          <p>{{ mark.point }}</p>
          <p class="small muted">
            {{ mark.status }} → {{ entry.result?.items[mark.index]?.status || '尚无最新评价' }}
          </p>
        </div>
      </template>
    </details>
  </div>
</template>
