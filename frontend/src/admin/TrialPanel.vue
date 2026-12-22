<script setup lang="ts">
import { computed, ref } from 'vue'
import { Play, CircleCheck, CircleHelp } from '@lucide/vue'
import { api } from '../api'
import { type BankQuestion, type TrialResult } from './types'
import GradeView from '../components/GradeView.vue'

const props = defineProps<{ question: BankQuestion }>()
const sample = ref(-1)
const free = ref('')
const running = ref(false)
const retrieval = ref(true)
const text = computed(() =>
  sample.value < 0 ? free.value : props.question.body.trials[sample.value]?.answer || ''
)
const trial = computed(() => props.question.body.trials[sample.value])
const outputs = ref<Record<string, TrialResult>>({})
const key = computed(() => JSON.stringify([text.value, retrieval.value]))
const output = computed(() => outputs.value[key.value])
const ok = computed(
  () =>
    trial.value &&
    output.value &&
    output.value.result.assessed === trial.value.scores.length &&
    trial.value.scores.every((n, i) => output.value.result.items[i].score === n)
)
async function run() {
  if (!text.value.trim() || running.value) return
  running.value = true
  const k = key.value
  try {
    outputs.value[k] = await api<TrialResult>('/admin/questions/' + props.question.id + '/trial', 'POST', {
      answer: text.value,
      retrieval: retrieval.value
    })
  } finally {
    running.value = false
  }
}
</script>
<template>
  <section class="surface stack">
    <h3>模型试评</h3>
    <div class="wrap">
      <button
        v-for="(t, i) in question.body.trials"
        :key="i"
        :class="sample === i ? 'primary' : 'secondary'"
        @click="sample = i"
      >
        {{ t.type }}
      </button>
      <button :class="sample === -1 ? 'primary' : 'secondary'" @click="sample = -1">自定义回答</button>
    </div>
    <template v-if="trial">
      <pre class="notice">{{ trial.answer }}</pre>
      <p>人工预期 · {{ trial.scores.join(' / ') }} 分</p>
      <p class="muted">{{ trial.reason }}　{{ trial.next }}</p>
    </template>
    <textarea
      v-else
      v-model="free"
      maxlength="4000"
      placeholder="输入独立的试评回答，验证评分与追问方式。"
    ></textarea>
    <div class="between wrap">
      <label class="row">
        <input type="checkbox" v-model="retrieval" />
        检索同类补充资料
      </label>
      <button class="primary" @click="run" :disabled="running || !text.trim()">
        <Play />
        {{ running ? '模型试评中…' : '开始试评' }}
      </button>
    </div>
    <small class="muted">
      评分始终使用已绑定的依据。切换补充检索可对比两次结果。每次试评会调用第三方模型，结果仅保留在本页。
    </small>
    <template v-if="output">
      <div class="notice stack-sm">
        <span v-if="trial" class="row" :class="ok ? 'done' : 'error'">
          <CircleCheck v-if="ok" :size="16" />
          <CircleHelp v-else :size="16" />
          {{ ok ? '各项得分与人工预期一致' : '分项存在差异，请核对' }}
        </span>
        <p>
          {{
            output.next
              ? '追问评分项 ' + (output.next.index + 1) + ' · ' + output.next.question
              : '转入下一题'
          }}
          · {{ (output.elapsedMs / 1000).toFixed(1) }} 秒
        </p>
      </div>
      <GradeView :result="output.result" />
    </template>
  </section>
</template>
