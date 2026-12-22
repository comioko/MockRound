import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import { router } from './router'
import { useApp } from './store'
import { notifyError } from './api'
import './style.css'

const app = createApp(App)
app.use(createPinia())
const state = useApp()
app.config.errorHandler = (error) => {
  if (import.meta.env.DEV) console.error(error)
  notifyError(error)
}
window.addEventListener('session-expired', () => {
  state.reset()
  void router.replace({ path: '/login', query: { next: router.currentRoute.value.fullPath } })
})
void state
  .start()
  .then(() => {
    app.use(router)
    return router.isReady()
  })
  .then(() => app.mount('#app'))
