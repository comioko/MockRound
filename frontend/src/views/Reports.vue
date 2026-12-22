<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ArrowRight, AudioLines, ChartNoAxesColumn, Trash2, FileText } from '@lucide/vue'
import { api, dateLabel, toast } from '../api'
import { interviewName, type Card } from '../interviews'

const rows = ref<Card[]>([])
const ready = ref(false)
const selected = ref<Card>()
const dialog = ref<HTMLDialogElement>()
async function load() {
  rows.value = await api<Card[]>('/interviews')
  ready.value = true
}
async function remove() {
  if (!selected.value) return
  await api('/interviews/' + selected.value.id, 'DELETE')
  toast('面试记录已删除')
  await load()
}
onMounted(load)
function confirmRemoval(r: Card) {
  selected.value = r
  dialog.value?.showModal()
}
</script>
<template>
  <section class="page stack">
    <div class="between wrap">
      <h1>面试报告</h1>
      <RouterLink to="/interview" class="primary">
        <AudioLines />
        开始新面试
      </RouterLink>
    </div>
    <div v-if="ready && !rows.length" class="surface empty">
      <ChartNoAxesColumn />
      <h3>还没有面试记录</h3>
      <p>完成面试后，你可以在这里查看各知识点得分、追问和建议。</p>
      <RouterLink to="/interview" class="link">
        准备第一场面试
        <ArrowRight />
      </RouterLink>
    </div>
    <div v-else-if="ready" class="list surface">
      <div class="report-card" v-for="r in rows" :key="r.id">
        <div class="grow stack-sm">
          <div class="meta-line wrap">
            <span class="tag" :class="{ green: r.finishedAt }">{{ r.finishedAt ? '已结束' : '进行中' }}</span>
            {{ dateLabel(r.createdAt) }} · #{{ r.id }}
            <span class="row" v-if="r.hasProject">
              <FileText />
              含项目经历
            </span>
          </div>
          <h3>{{ interviewName(r) }}</h3>
          <p class="muted small">
            {{ r.kind === 'TECH' ? r.difficulty + '难度' : r.direction }} ·
            {{ r.guided ? '辅导模式' : '模拟模式' }}{{ r.tailored ? ' · 岗位组卷' : '' }} · 已答
            {{ r.answered }} / {{ r.count }} 道主问题 · {{ r.followUps }} 次追问
          </p>
        </div>
        <div class="row">
          <RouterLink
            :class="r.finishedAt ? 'secondary' : 'primary'"
            :to="(r.finishedAt ? '/reports/' : '/interview/') + r.id"
          >
            {{ r.finishedAt ? '查看报告' : '继续面试' }}
            <ArrowRight />
          </RouterLink>
          <button class="icon muted" :aria-label="'删除面试 ' + r.id" @click="confirmRemoval(r)">
            <Trash2 />
          </button>
        </div>
      </div>
    </div>
    <dialog ref="dialog" class="surface">
      <form method="dialog" class="stack">
        <h3>删除面试 #{{ selected?.id }}？</h3>
        <p>本场问答、项目快照和报告将一并删除，无法恢复。已保存的专项练习仍会保留。</p>
        <div class="row">
          <button class="secondary">取消</button>
          <button class="danger" @click="remove">确认删除</button>
        </div>
      </form>
    </dialog>
  </section>
</template>
