import { createRouter, createWebHistory } from 'vue-router'
import { useApp } from './store'
import Home from './views/Home.vue'
import Login from './views/Login.vue'
import Practice from './views/Practice.vue'

export const router = createRouter({
  history: createWebHistory(),
  scrollBehavior: () => ({ top: 0 }),
  routes: [
    { path: '/', component: Home, meta: { title: '首页', public: true } },
    { path: '/login', component: Login, meta: { title: '账号登录', public: true } },
    { path: '/practice', component: Practice, meta: { title: '专项练习', public: true } },
    { path: '/practice/:id', component: () => import('./views/Solve.vue'), meta: { title: '练习答题' } },
    { path: '/review', component: () => import('./views/Review.vue'), meta: { title: '我的复习' } },
    { path: '/interview', component: () => import('./views/Prepare.vue'), meta: { title: '面试准备' } },
    {
      path: '/interview/:id',
      component: () => import('./views/Room.vue'),
      meta: { title: '模拟面试', fullscreen: true }
    },
    { path: '/reports', component: () => import('./views/Reports.vue'), meta: { title: '面试记录' } },
    { path: '/reports/:id', component: () => import('./views/Report.vue'), meta: { title: '面试报告' } },
    { path: '/profile', component: () => import('./views/Profile.vue'), meta: { title: '个人设置' } },
    {
      path: '/admin',
      component: () => import('./views/Admin.vue'),
      meta: { title: '题库管理', admin: true }
    },
    { path: '/:pathMatch(.*)*', redirect: '/' }
  ]
})

router.beforeEach((to) => {
  const state = useApp()
  if (!to.meta.public && !state.user) return { path: '/login', query: { next: to.fullPath } }
  if (to.meta.admin && !state.isAdmin) return '/'
  if (to.path === '/login' && state.user) return '/'
  document.title = String(to.meta.title) + ' · MockRound'
})
