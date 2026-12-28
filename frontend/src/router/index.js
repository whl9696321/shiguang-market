import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', name: 'home', component: () => import('../views/HomeView.vue'), meta: { title: '首页' } },
  { path: '/market', name: 'market', component: () => import('../views/MarketView.vue'), meta: { title: '逛市场' } },
  { path: '/product/:id', name: 'product', component: () => import('../views/ProductDetailView.vue'), meta: { title: '商品详情' } },
  { path: '/pay/:token', name: 'pay', component: () => import('../views/PayView.vue'), meta: { title: '扫码收银台' } },
  { path: '/publish', name: 'publish', component: () => import('../views/PublishView.vue'), meta: { title: '发布闲置', requiresAuth: true } },
  { path: '/login', name: 'login', component: () => import('../views/LoginView.vue'), meta: { title: '登录 / 注册' } },
  { path: '/me', name: 'me', component: () => import('../views/ProfileView.vue'), meta: { title: '个人中心', requiresAuth: true } },
  { path: '/dashboard', name: 'dashboard', component: () => import('../views/DashboardView.vue'), meta: { title: '数据看板' } },
  { path: '/:pathMatch(.*)*', redirect: '/' }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) return savedPosition
    return { top: 0 }
  }
})

router.beforeEach((to) => {
  document.title = `${to.meta.title || ''} · 拾光集市`
  if (to.meta.requiresAuth && !localStorage.getItem('sg_token')) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  return true
})

export default router
