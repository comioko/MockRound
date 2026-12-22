<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Sun, Moon, ArrowRight, ChevronDown, LogOut, UserRound, LayoutDashboard } from '@lucide/vue'
import { useApp } from './store'

const state = useApp()
const route = useRoute()
const router = useRouter()
const menu = ref(false)
const nav = [
  ['/', '首页'],
  ['/practice', '专项练习'],
  ['/review', '我的复习'],
  ['/reports', '面试报告']
]
const section = computed(() => '/' + route.path.split('/')[1])
const admin = computed(() => route.meta.admin)
async function exit() {
  menu.value = false
  await state.logout()
  await router.push('/')
}
</script>

<template>
  <div class="shell" :class="{ admin, sky: state.sky && !admin }" @keydown.esc="menu = false">
    <header class="site-header" v-if="!route.meta.fullscreen">
      <div class="top container">
        <RouterLink class="logo" to="/" aria-label="MockRound 首页">
          <img src="/mark.svg" alt="" />
          MockRound
        </RouterLink>
        <nav v-if="route.path !== '/login' && !admin" aria-label="学生导航">
          <RouterLink v-for="[url, label] in nav" :key="url" :to="url" :class="{ selected: section === url }">
            {{ label }}
          </RouterLink>
        </nav>
        <div class="row site-actions">
          <button
            v-if="!admin"
            class="icon theme-switch"
            @click="state.toggleTheme"
            :aria-label="state.sky ? '切换到极光主题' : '切换到晴空蓝主题'"
            :title="state.sky ? '切换到极光主题' : '切换到晴空蓝主题'"
          >
            <Moon v-if="state.sky" />
            <Sun v-else />
          </button>
          <RouterLink v-if="route.path === '/login'" to="/" class="muted">返回首页</RouterLink>
          <div v-else-if="state.user" class="account-menu">
            <button class="profile" @click="menu = !menu" :aria-expanded="menu">
              <span class="avatar">{{ state.user.displayName.slice(0, 1) }}</span>
              <span class="account-name">{{ state.user.displayName }}</span>
              <ChevronDown :size="15" />
            </button>
            <template v-if="menu">
              <button class="scrim" aria-label="关闭菜单" @click="menu = false"></button>
              <div class="popover" @click="menu = false">
                <RouterLink v-if="state.isAdmin" :to="admin ? '/' : '/admin'">
                  <LayoutDashboard />
                  {{ admin ? '返回学生端' : '题库管理' }}
                </RouterLink>
                <RouterLink to="/profile">
                  <UserRound />
                  个人设置
                </RouterLink>
                <button @click="exit">
                  <LogOut />
                  退出登录
                </button>
              </div>
            </template>
          </div>
          <RouterLink v-else class="signin" to="/login">
            登录 / 注册
            <ArrowRight :size="16" />
          </RouterLink>
        </div>
      </div>
    </header>
    <main :class="{ container: !route.meta.fullscreen }">
      <div v-if="state.problem" class="warning row">
        数据加载失败，已保留当前页面。
        <button class="link" @click="state.refresh()">重新加载</button>
      </div>
      <RouterView :key="route.path" />
    </main>
  </div>
</template>
