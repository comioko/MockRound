<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ArrowRight, Eye, EyeOff, AudioLines } from '@lucide/vue'
import { useApp } from '../store'
import { RequestError } from '../api'

const app = useApp()
const route = useRoute()
const router = useRouter()
const create = ref(false)
const show = ref(false)
const error = ref('')
const busy = ref(false)
const form = reactive({ username: '', password: '', displayName: '' })
async function submit() {
  if (busy.value) return
  error.value = ''
  busy.value = true
  try {
    await app.enter(form, create.value)
    const next = String(route.query.next || '')
    await router.replace(
      /^\/(?![\/\\])/.test(next) && !next.startsWith('/login') ? next : app.isAdmin ? '/admin' : '/'
    )
  } catch (e) {
    error.value = e instanceof RequestError ? e.message : '登录失败，请稍后重试'
  } finally {
    busy.value = false
  }
}
function toggleMode() {
  create.value = !create.value
  error.value = ''
}
</script>

<template>
  <section class="login-layout">
    <div class="login-art">
      <img v-if="app.sky" src="../assets/sky-mentor.svg" alt="" />
      <img v-else src="../assets/aurora.svg" alt="" />
      <div>
        <AudioLines />
        模拟面试 · 专项练习 · 逐项复盘
      </div>
    </div>
    <form class="surface stack login-form" @submit.prevent="submit">
      <h1>{{ create ? '创建学生账号' : '欢迎回来' }}</h1>
      <label>
        账号
        <input
          v-model.trim="form.username"
          required
          autocomplete="username"
          minlength="3"
          maxlength="32"
          pattern="[A-Za-z0-9_]+"
          placeholder="3–32 位字母、数字或下划线"
        />
      </label>
      <label v-if="create">
        昵称
        <input v-model.trim="form.displayName" maxlength="32" placeholder="选填，默认展示账号" />
      </label>
      <label>
        密码
        <span class="input-box">
          <input
            v-model="form.password"
            :type="show ? 'text' : 'password'"
            minlength="8"
            maxlength="72"
            required
            placeholder="至少 8 位"
            :autocomplete="create ? 'new-password' : 'current-password'"
          />
          <button
            type="button"
            class="icon"
            @click="show = !show"
            :aria-label="show ? '隐藏密码' : '显示密码'"
          >
            <EyeOff v-if="show" />
            <Eye v-else />
          </button>
        </span>
      </label>
      <div role="alert" class="error" v-if="error">{{ error }}</div>
      <button class="primary" :disabled="busy">
        {{ busy ? '正在提交…' : create ? '注册并登录' : '登录' }}
        <ArrowRight />
      </button>
      <button class="link" type="button" @click="toggleMode">
        {{ create ? '已有账号？去登录' : '还没有账号？注册学生账号' }}
      </button>
    </form>
  </section>
</template>
