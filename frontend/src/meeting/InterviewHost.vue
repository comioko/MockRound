<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import type { HostState } from './portrait'

const props = defineProps<HostState>()
const surface = ref<HTMLCanvasElement>()
const live = ref(false)
const life = new AbortController()
function fallback() {
  live.value = false
  life.abort()
}
onMounted(async () => {
  const canvas = surface.value!
  if (!window.WebGL2RenderingContext) return
  try {
    const { attachPortrait } = await import('./portrait')
    if (!life.signal.aborted) live.value = await attachPortrait(canvas, props, life.signal)
  } catch {
    fallback()
  }
})
onBeforeUnmount(fallback)
</script>

<template>
  <div class="meeting-host" aria-hidden="true">
    <div class="office-chair"></div>
    <img v-if="!live" src="./interviewer.webp" alt="" />
    <canvas ref="surface" :class="{ live }" @webglcontextlost="fallback" />
  </div>
</template>

<style scoped>
.meeting-host {
  position: absolute;
  height: 100%;
  aspect-ratio: 1.1;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
}
.office-chair {
  position: absolute;
  bottom: 0;
  left: 19%;
  width: 62%;
  height: 44%;
  border-radius: 32% 32% 0 0 / 25% 25% 0 0;
  background: linear-gradient(90deg, #35373c, #57585d 3%, #262a32 10%, #21252b 92%, #53545a 97%, #35363d);
  box-shadow: 0 -6px 12px #291c252e;
  filter: blur(2px);
}
canvas,
img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
}
canvas:not(.live) {
  visibility: hidden;
}
</style>
