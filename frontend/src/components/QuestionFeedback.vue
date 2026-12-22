<script setup lang="ts">
import { ref } from 'vue'
import { MessageSquareWarning } from '@lucide/vue'
import { api, toast } from '../api'
const props = defineProps<{ id: number }>()
const text = ref('')
const open = ref(false)
async function send() {
  if (!text.value.trim()) return
  await api('/questions/' + props.id + '/feedback', 'POST', { message: text.value })
  text.value = ''
  open.value = false
  toast('反馈已提交，处理结果可在个人设置查看')
}
</script>
<template>
  <div class="stack-sm">
    <button class="link" @click="open = !open">
      <MessageSquareWarning />
      题目纠错与评价反馈
    </button>
    <form v-if="open" class="stack-sm" @submit.prevent="send">
      <textarea
        required
        v-model="text"
        maxlength="1000"
        placeholder="说明有疑问的要点或依据，请勿填写个人隐私信息"
      ></textarea>
      <div><button class="secondary">提交反馈</button></div>
    </form>
  </div>
</template>
