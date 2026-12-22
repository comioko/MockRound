<script setup lang="ts">
import { ref } from 'vue'
import { Check, ChevronsUpDown } from '@lucide/vue'
import type { AudioPhase, Playback } from '../audio'
import { hosts, type Interviewer } from './interviewers'
import InterviewHost from './InterviewHost.vue'

defineProps<{ phase: AudioPhase; playback?: Playback; disabled: boolean }>()
const host = defineModel<Interviewer>({ required: true })
const expanded = ref(false)
</script>

<template>
  <section class="host-picker" aria-label="面试官形象">
    <div class="host-preview">
      <InterviewHost :key="host.id" :host="host" :phase="phase" :playback="playback" />
      <div class="preview-label">
        <span aria-live="polite">{{ host.name }}</span>
        <button type="button" :aria-expanded="expanded" :disabled="disabled" @click="expanded = !expanded">
          <ChevronsUpDown :size="15" />
          {{ expanded ? '收起列表' : '更换面试官' }}
        </button>
      </div>
    </div>
    <div v-if="expanded" class="host-list" role="group" aria-label="选择面试官">
      <button
        v-for="person in hosts"
        :key="person.id"
        :aria-pressed="person.id === host.id"
        type="button"
        :disabled="disabled"
        :aria-label="person.name + ' · ' + person.style"
        @click="host = person"
      >
        <div>
          <img :src="person.poster" alt="" />
          <Check v-if="person.id === host.id" :size="18" />
        </div>
        <b>{{ person.name }}</b>
        <small>{{ person.style }}</small>
      </button>
    </div>
  </section>
</template>

<style scoped>
.host-preview {
  background: #978b82 center 40% / cover url('./office.jpg');
  position: relative;
  height: clamp(182px, 23vh, 242px);
  overflow: clip;
  border-radius: 15px;
}
.preview-label {
  position: absolute;
  inset: auto 0 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 28px 12px 10px 16px;
  color: white;
  font-size: 14px;
  font-weight: 550;
  background: linear-gradient(transparent, #060b1db5);
}
.preview-label button {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  padding: 7px 10px;
  background: #0b132ac9;
  border: 1px solid #ffffff4d;
  border-radius: 10px;
}
.preview-label button:hover {
  background: #0b132a;
}
.host-list {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  margin-top: 12px;
}
.host-list button {
  border-radius: 12px;
  border: 1px solid var(--line);
  color: var(--ink);
  background: var(--wash);
  padding: 5px 5px 8px;
  font-size: 13px;
  line-height: 1.55;
}
.host-list button[aria-pressed='true'],
.host-list button:hover {
  color: var(--accent);
  background: color-mix(in srgb, var(--accent) 10%, transparent);
  border-color: var(--accent);
}
.host-list button div {
  position: relative;
  height: 68px;
  background: linear-gradient(135deg, #d6e1e9, #b0a89c);
  border-radius: 8px;
  overflow: clip;
  margin-bottom: 5px;
}
.host-list img {
  height: 108%;
  margin: 0 auto;
}
.host-list svg {
  position: absolute;
  right: 3px;
  bottom: 3px;
  color: #102642;
  background: #8ef1ee;
  border-radius: 50%;
  padding: 3px;
  stroke-width: 3;
}
.host-list b {
  font-weight: 550;
}
.host-list small {
  display: block;
  color: var(--muted);
  font-size: 12px;
}
@media (max-width: 450px) {
  .host-list {
    gap: 5px;
  }
  .host-list button {
    padding: 3px 3px 5px;
  }
  .host-list button div {
    height: 55px;
  }
  .host-list small {
    font-size: 11px;
  }
}
</style>
