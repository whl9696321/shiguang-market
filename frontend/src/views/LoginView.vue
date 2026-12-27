<template>
  <div class="login-page">
    <div class="login-box panel">
      <!-- 左侧品牌视觉（前端本地图片） -->
      <div class="left" :style="{ backgroundImage: `url(${sideImg})` }">
        <div class="left-mask"></div>
        <div class="left-text">
          <img :src="logo" class="logo" alt="logo" />
          <h2>拾光集市</h2>
          <p>校园二手闲置交易平台<br />让每一件闲置，都遇见下一位主人</p>
          <div class="chips">
            <span>📦 多图上传</span><span>🎨 主色提取</span><span>🤝 同校面交</span><span>📊 数据看板</span>
          </div>
        </div>
      </div>

      <!-- 右侧表单 -->
      <div class="right">
        <el-tabs v-model="tab" stretch>
          <el-tab-pane label="登录" name="login">
            <el-form :model="loginForm" :rules="loginRules" ref="loginRef" label-position="top" size="large" @keyup.enter="doLogin">
              <el-form-item label="用户名" prop="username">
                <el-input v-model="loginForm.username" placeholder="请输入用户名" :prefix-icon="User" />
              </el-form-item>
              <el-form-item label="密码" prop="password">
                <el-input v-model="loginForm.password" type="password" show-password placeholder="请输入密码" :prefix-icon="Lock" />
              </el-form-item>
              <el-button type="primary" size="large" round class="full-btn" :loading="loading" @click="doLogin">登 录</el-button>
            </el-form>
            <div class="demo-tip">
              <span>演示账号：<b>demo</b> / <b>123456</b></span>
              <el-button link type="primary" @click="fillDemo">一键填入</el-button>
            </div>
          </el-tab-pane>

          <el-tab-pane label="注册" name="register">
            <el-form :model="regForm" :rules="regRules" ref="regRef" label-position="top" size="large">
              <el-form-item label="用户名" prop="username">
                <el-input v-model="regForm.username" placeholder="3-20 位字母、数字或下划线" />
              </el-form-item>
              <el-form-item label="昵称" prop="nickname">
                <el-input v-model="regForm.nickname" placeholder="别人看到的名字" maxlength="16" />
              </el-form-item>
              <el-form-item label="校区">
                <el-select v-model="regForm.campus" style="width: 100%">
                  <el-option label="东校区" value="东校区" /><el-option label="西校区" value="西校区" /><el-option label="南校区" value="南校区" />
                </el-select>
              </el-form-item>
              <el-form-item label="密码" prop="password">
                <el-input v-model="regForm.password" type="password" show-password placeholder="至少 6 位" />
              </el-form-item>
              <el-form-item label="确认密码" prop="confirm">
                <el-input v-model="regForm.confirm" type="password" show-password placeholder="再输一次密码" />
              </el-form-item>
              <el-button type="primary" size="large" round class="full-btn" :loading="loading" @click="doRegister">注 册 并 登 录</el-button>
            </el-form>
          </el-tab-pane>
        </el-tabs>
      </div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { User, Lock } from '@element-plus/icons-vue'
import { useUserStore } from '../stores/user'
import logo from '../assets/logo.svg'
import sideImg from '../assets/banners/banner-2.jpg'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const tab = ref(route.query.tab === 'register' ? 'register' : 'login')
const loading = ref(false)
const loginRef = ref(null)
const regRef = ref(null)

const loginForm = reactive({ username: '', password: '' })
const loginRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

const regForm = reactive({ username: '', nickname: '', campus: '东校区', password: '', confirm: '' })
const regRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]{3,20}$/, message: '3-20 位字母、数字或下划线', trigger: 'blur' }
  ],
  nickname: [{ required: true, message: '请输入昵称', trigger: 'blur' }],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, message: '密码至少 6 位', trigger: 'blur' }
  ],
  confirm: [
    {
      validator: (rule, value, cb) => (value === regForm.password ? cb() : cb(new Error('两次输入的密码不一致'))),
      trigger: 'blur'
    }
  ]
}

function fillDemo() {
  loginForm.username = 'demo'
  loginForm.password = '123456'
}

function safeRedirect() {
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
  if (!redirect) return '/'
  // 仅允许站内相对路径：以 / 开头、不以 // 开头、不含协议头或 ://
  if (!redirect.startsWith('/') || redirect.startsWith('//')) return '/'
  if (redirect.includes('://') || /^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(redirect)) return '/'
  return redirect
}

function afterLogin() {
  router.replace(safeRedirect())
}

async function doLogin() {
  if (loading.value) return
  try {
    await loginRef.value.validate()
  } catch {
    return
  }
  loading.value = true
  try {
    await userStore.login({ username: loginForm.username, password: loginForm.password })
    ElMessage.success(`欢迎回来，${userStore.user?.nickname || ''}`)
    afterLogin()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function doRegister() {
  if (loading.value) return
  try {
    await regRef.value.validate()
  } catch {
    return
  }
  loading.value = true
  try {
    await userStore.register({ username: regForm.username, nickname: regForm.nickname, campus: regForm.campus, password: regForm.password })
    ElMessage.success('注册成功，已自动登录')
    afterLogin()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page { min-height: calc(100vh - 66px); display: flex; align-items: center; justify-content: center; padding: 36px 20px; background: radial-gradient(900px 400px at 10% 0%, #e3f1e8 0%, transparent 60%), radial-gradient(700px 300px at 100% 100%, #e9f4ee 0%, transparent 55%); }
.login-box { width: 940px; max-width: 100%; display: grid; grid-template-columns: 380px 1fr; overflow: hidden; border-radius: 22px; }
.left { position: relative; background-size: cover; background-position: center; min-height: 520px; }
.left-mask { position: absolute; inset: 0; background: linear-gradient(160deg, rgba(20, 58, 41, .88), rgba(20, 58, 41, .52)); }
.left-text { position: relative; z-index: 1; color: #fff; padding: 40px 32px; }
.left-text .logo { width: 52px; height: 52px; }
.left-text h2 { margin: 16px 0 8px; font-size: 28px; letter-spacing: 2px; }
.left-text p { margin: 0; opacity: .88; line-height: 1.8; font-size: 14px; }
.chips { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 26px; }
.chips span { background: rgba(255, 255, 255, .16); border: 1px solid rgba(255, 255, 255, .25); padding: 5px 12px; border-radius: 999px; font-size: 12px; }
.right { padding: 26px 40px 30px; }
.full-btn { width: 100%; margin-top: 6px; }
.demo-tip { display: flex; align-items: center; justify-content: space-between; margin-top: 14px; font-size: 13px; color: var(--sg-muted); background: var(--sg-green-light); border-radius: 10px; padding: 8px 14px; }
.demo-tip b { color: var(--sg-green-dark); }
@media (max-width: 860px) { .login-box { grid-template-columns: 1fr; } .left { min-height: 200px; } }
</style>