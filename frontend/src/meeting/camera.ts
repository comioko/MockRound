import { onBeforeUnmount, onMounted, ref, type Ref } from 'vue'

// The preview never joins the microphone stream or passes through the speech API.
export function useCamera(video: Ref<HTMLVideoElement | undefined>) {
  const camera = ref<'off' | 'pending' | 'on'>('off')
  const cameraError = ref('')
  let stream: MediaStream | undefined
  let generation = 0

  function closeCamera() {
    generation++
    camera.value = 'off'
    if (video.value) video.value.srcObject = null
    stream?.getTracks().forEach((track) => {
      track.onended = null
      track.stop()
    })
    stream = undefined
  }

  async function toggleCamera() {
    if (camera.value !== 'off') return closeCamera()
    cameraError.value = ''
    camera.value = 'pending'
    const current = ++generation
    try {
      const source = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: 'user', width: { ideal: 480 }, height: { ideal: 270 } },
        audio: false
      })
      if (generation !== current || !video.value) {
        source.getTracks().forEach((track) => track.stop())
        return
      }
      stream = source
      const track = stream.getVideoTracks()[0]
      if (track?.readyState !== 'live') throw new Error()
      track.onended = () => {
        if (generation !== current) return
        closeCamera()
        cameraError.value = '摄像头已断开，可重新开启预览。'
      }
      video.value.srcObject = stream
      await video.value.play()
      if (generation === current) camera.value = 'on'
    } catch (error) {
      if (generation !== current) return
      closeCamera()
      cameraError.value =
        error instanceof DOMException && error.name === 'NotAllowedError'
          ? '未获得摄像头权限。你可以继续面试，或在浏览器中允许后重试。'
          : '摄像头暂时不可用，请检查设备是否被占用。你仍可继续面试。'
    }
  }
  onMounted(() => window.addEventListener('pagehide', closeCamera))
  onBeforeUnmount(() => {
    window.removeEventListener('pagehide', closeCamera)
    closeCamera()
  })
  return { camera, cameraError, closeCamera, toggleCamera }
}
