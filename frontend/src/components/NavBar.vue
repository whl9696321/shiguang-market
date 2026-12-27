<template>
  <header class="nav">
    <div class="nav-inner">
      <router-link to="/" class="brand" aria-label="拾光集市首页">
        <img :src="logo" alt="拾光集市" class="brand-logo" />
        <div class="brand-text">
          <strong>拾光集市</strong>
          <span>校园二手 · 让闲置流动</span>
        </div>
      </router-link>

      <nav class="links" aria-label="主导航">
        <router-link to="/" class="link" :class="{ active: route.path === '/' }">首页</router-link>
        <router-link to="/market" class="link" :class="{ active: route.path.startsWith('/market') }">逛市场</router-link>
        <router-link to="/publish" class="link" :class="{ active: route.path.startsWith('/publish') }">
          <el-icon aria-hidden="true"><Plus /></el-icon> 发布闲置
        </router-link>
        <router-link to="/dashboard" class="link" :class="{ active: route.path.startsWith('/dashboard') }">
          <el-icon aria-hidden="true"><DataAnalysis /></el-icon> 数据看板
        </router-link>
      </nav>

      <div class="right">
        <template v-if="userStore.isLogin">
          <el-dropdown trigger="click" @command="onCommand">
            <div class="user-chip" role="button" tabindex="0" aria-label="用户菜单" aria-haspopup="menu">
              <span class="avatar" :style="{ background: avatarColor }">{{ initial }}</span>
              <span class="nickname">{{ userStore.user?.nickname || userStore.user?.username }}</span>
              <el-icon aria-hidden="true"><ArrowDown /></el-icon>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="me"><el-icon aria-hidden="true"><User /></el-icon>个人中心</el-dropdown-item>
                <el-dropdown-item command="publish"><el-icon aria-hidden="true"><Plus /></el-icon>发布闲置</el-dropdown-item>
                <el-dropdown-item divided command="logout"><el-icon aria-hidden="true"><SwitchButton /></el-icon>退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </template>
        <template v-else>
          <el-button type="primary" round @click="router.push('/login')">登录 / 注册</el-button>
        </template>
      </div>
    </div>
  </header>
</template>

<script setup>
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../stores/user'
import logo from '../assets/logo.svg'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const initial = computed(() => (userStore.user?.nickname || userStore.user?.username || '拾').slice(0, 1).toUpperCase())
const colors = ['#2f7d5b', '#3b82f6', '#f59e0b', '#ec4899', '#8b5cf6', '#14b8a6', '#f43f5e']
const avatarColor = computed(() => colors[(userStore.user?.id || 0) % colors.length])

onMounted(() => {
  if (userStore.token) userStore.fetchMe()
})

function onCommand(cmd) {
  if (cmd === 'me') router.push('/me')
  if (cmd === 'publish') router.push('/publish')
  if (cmd === 'logout') {
    userStore.logout()
    ElMessage.success('已退出登录')
    if (route.meta.requiresAuth) router.push('/')
  }
}
</script>

<style scoped>
.nav { position: sticky; top: 0; z-index: 50; background: rgba(255, 255, 255, .92); backdrop-filter: blur(10px); border-bottom: 1px solid var(--sg-line); }
.nav-inner { max-width: 1200px; margin: 0 auto; height: 66px; padding: 0 20px; display: flex; align-items: center; gap: 28px; }
.brand { display: flex; align-items: center; gap: 10px; flex: none; }
.brand-logo { width: 38px; height: 38px; }
.brand-text { display: flex; flex-direction: column; line-height: 1.15; }
.brand-text strong { font-size: 19px; letter-spacing: 1px; color: var(--sg-green-dark); }
.brand-text span { font-size: 11px; color: var(--sg-muted); letter-spacing: .5px; }
.links { display: flex; align-items: center; gap: 6px; flex: 1; min-width: 0; overflow-x: auto; scrollbar-width: none; }
.links::-webkit-scrollbar { display: none; }
.link { display: inline-flex; align-items: center; gap: 4px; padding: 8px 14px; border-radius: 999px; font-size: 15px; color: #40524a; transition: all .15s; white-space: nowrap; }
.link:hover { background: var(--sg-green-light); color: var(--sg-green-dark); }
.link.active { background: var(--sg-green); color: #fff; font-weight: 600; }
.right { flex: none; }
.user-chip { display: flex; align-items: center; gap: 8px; padding: 5px 10px 5px 5px; border-radius: 999px; cursor: pointer; border: 1px solid var(--sg-line); background: #fff; }
.user-chip:hover { border-color: var(--sg-green); }
.user-chip:focus-visible { outline: 2px solid var(--sg-green); outline-offset: 2px; }
.avatar { width: 30px; height: 30px; border-radius: 50%; color: #fff; display: inline-flex; align-items: center; justify-content: center; font-weight: 700; font-size: 14px; flex: none; }
.nickname { font-size: 14px; max-width: 110px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

@media (max-width: 768px) {
  .nav-inner { height: auto; min-height: 60px; padding: 10px 14px; gap: 12px; }
  .brand-text span { display: none; }
  .brand-text strong { font-size: 17px; }
  .link { padding: 7px 10px; font-size: 14px; }
  .nickname { max-width: 72px; }
}
</style>
