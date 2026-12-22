import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { api, storeToken, token, notifyError } from './api'
import type { User, Session, Catalog, Progress } from './types'

export const useApp = defineStore('mockround', () => {
  const user = ref<User | null>(null)
  const catalog = ref<Catalog>({ topics: [], questions: [] })
  const progress = ref<Progress[]>([])
  const ready = ref(false)
  const problem = ref(false)
  const sky = ref(localStorage.getItem('mockround.theme') === 'sky')
  function toggleTheme() {
    sky.value = !sky.value
    localStorage.setItem('mockround.theme', sky.value ? 'sky' : 'aurora')
  }
  const isAdmin = computed(() => user.value?.role === 'ADMIN')
  const topics = computed(() => catalog.value.topics)
  const directions = computed(() => [...new Set(topics.value.flatMap((t) => t.directions.split(',')))])
  const preference = 'mockround.direction'
  const preferred = ref(sessionStorage.getItem(preference))
  const direction = computed(
    () => directions.value.find((d) => d === preferred.value) || directions.value[0] || ''
  )
  function chooseDirection(value: string) {
    if (!directions.value.includes(value)) return
    preferred.value = value
    sessionStorage.setItem(preference, value)
  }
  const questions = computed(() => catalog.value.questions)

  function topicName(id: number) {
    return topics.value.find((t) => t.id === id)?.name || '未分类'
  }
  function status(family: string) {
    return progress.value.find((s) => s.family === family)
  }
  async function refresh() {
    problem.value = false
    try {
      catalog.value = await api<Catalog>('/catalog')
      if (user.value) progress.value = await api<Progress[]>('/progress')
    } catch (e) {
      problem.value = true
      notifyError(e)
    }
  }

  async function start() {
    if (token()) {
      try {
        user.value = await api<User>('/auth/me')
      } catch {
        storeToken(null)
      }
    }
    await refresh()
    ready.value = true
  }

  async function enter(form: { username: string; password: string; displayName: string }, register: boolean) {
    const data = await api<Session>(register ? '/auth/register' : '/auth/login', 'POST', form)
    storeToken(data.token)
    user.value = data.user
    await refresh()
  }

  function reset() {
    storeToken(null)
    user.value = null
    progress.value = []
  }

  async function logout() {
    try {
      await api('/auth/logout', 'POST')
    } finally {
      reset()
    }
  }

  return {
    sky,
    toggleTheme,
    user,
    isAdmin,
    topics,
    directions,
    direction,
    chooseDirection,
    questions,
    progress,
    ready,
    problem,
    start,
    enter,
    topicName,
    status,
    refresh,
    logout,
    reset
  }
})
