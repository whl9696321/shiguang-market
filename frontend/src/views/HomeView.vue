<template>
  <div>
    <!-- 顶部轮播（前端本地图片资源） -->
    <section class="hero">
      <el-carousel height="380px" :interval="4500" arrow="hover" indicator-position="none">
        <el-carousel-item v-for="(b, i) in banners" :key="i">
          <div class="slide" :style="{ backgroundImage: `url(${b.img})` }" :aria-label="b.title" role="img">
            <div class="slide-mask"></div>
            <div class="slide-text">
              <span class="eyebrow">{{ b.eyebrow }}</span>
              <h1>{{ b.title }}</h1>
              <p>{{ b.desc }}</p>
              <el-button type="primary" size="large" round @click="router.push(b.to)">{{ b.cta }}</el-button>
            </div>
          </div>
        </el-carousel-item>
      </el-carousel>
    </section>

    <div class="page">
      <!-- 平台数据条 -->
      <div class="stats panel" v-loading="loading">
        <div class="stat"><strong>{{ formatNum(stats.onSale) }}</strong><span>在售宝贝</span></div>
        <div class="divider"></div>
        <div class="stat"><strong>{{ formatNum(stats.completedOrders) }}</strong><span>已完成交易</span></div>
        <div class="divider"></div>
        <div class="stat"><strong>{{ formatNum(stats.users) }}</strong><span>注册同学</span></div>
        <div class="divider"></div>
        <div class="stat"><strong>¥{{ formatNum(stats.gmv) }}</strong><span>累计成交额</span></div>
      </div>

      <!-- 分类（为空时隐藏整区） -->
      <template v-if="categories.length">
        <div class="section-head">
          <h2>按分类淘 <span class="sub">毕业季 / 开学季，闲置都有新主人</span></h2>
          <span class="more" @click="router.push('/market')">全部商品 →</span>
        </div>
        <div class="cat-grid">
          <div v-for="c in categories" :key="c.id" class="cat-item" @click="router.push({ path: '/market', query: { category: c.id } })">
            <span class="cat-icon" :style="{ background: c.color + '1c', color: c.color }">
              <el-icon :size="22"><component :is="c.icon" /></el-icon>
            </span>
            <span class="cat-name">{{ c.name }}</span>
          </div>
        </div>
      </template>

      <!-- 热门 -->
      <template v-if="loading">
        <div class="section-head">
          <h2>🔥 热门好物 <span class="sub">按浏览热度排序</span></h2>
        </div>
        <div class="grid">
          <div v-for="i in 8" :key="`sk-h-${i}`" class="sk-card">
            <el-skeleton animated :rows="4" />
          </div>
        </div>
      </template>
      <template v-else>
        <div class="section-head">
          <h2>🔥 热门好物 <span class="sub">按浏览热度排序</span></h2>
          <span class="more" @click="router.push({ path: '/market', query: { sort: 'hot' } })">查看更多 →</span>
        </div>
        <div class="grid">
          <ProductCard v-for="p in hot" :key="p.id" :item="p" />
        </div>

        <!-- 最新 -->
        <div class="section-head">
          <h2>🆕 最新上架 <span class="sub">刚发布的宝贝</span></h2>
          <span class="more" @click="router.push({ path: '/market', query: { sort: 'new' } })">查看更多 →</span>
        </div>
        <div class="grid">
          <ProductCard v-for="p in latest" :key="p.id" :item="p" />
        </div>
      </template>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import http from '../api/http'
import ProductCard from '../components/ProductCard.vue'
import b1 from '../assets/banners/banner-1.jpg'
import b2 from '../assets/banners/banner-2.jpg'
import b3 from '../assets/banners/banner-3.jpg'

const router = useRouter()
const banners = [
  { img: b1, eyebrow: 'SHIGUANG MARKET', title: '毕业季，让闲置流动起来', desc: '教材、台灯、自行车…… 把带不走的留给下一位同学', cta: '去逛逛 →', to: '/market' },
  { img: b2, eyebrow: 'CAMPUS SECOND-HAND', title: '数码好物 · 当面验货', desc: '平板、耳机、相机，同校交易更安心', cta: '看看数码 3C →', to: { path: '/market', query: { sort: 'hot' } } },
  { img: b3, eyebrow: 'GREEN CAMPUS', title: '一键发布，闲置秒变零花钱', desc: '上传图片自动提取主色调 · 相似商品智能推荐', cta: '我要发布 →', to: '/publish' }
]

const categories = ref([])
const hot = ref([])
const latest = ref([])
const loading = ref(true)
const stats = reactive({ onSale: 0, completedOrders: 0, users: 0, gmv: 0 })

function formatNum(v) {
  const n = Number(v || 0)
  if (!Number.isFinite(n)) return 0
  return n.toLocaleString('zh-CN', { maximumFractionDigits: 0 })
}

onMounted(async () => {
  const results = await Promise.allSettled([
    http.get('/categories'),
    http.get('/products', { params: { sort: 'hot', pageSize: 8 } }),
    http.get('/products', { params: { sort: 'new', pageSize: 4 } }),
    http.get('/dashboard/overview')
  ])
  const [cats, hotRes, newRes, dash] = results
  if (cats.status === 'fulfilled') categories.value = cats.value.list || []
  if (hotRes.status === 'fulfilled') hot.value = hotRes.value.list || []
  if (newRes.status === 'fulfilled') latest.value = newRes.value.list || []
  if (dash.status === 'fulfilled' && dash.value?.local) Object.assign(stats, dash.value.local)

  const failed = results.filter((r) => r.status === 'rejected')
  if (failed.length) ElMessage.warning('部分内容加载失败，请稍后刷新重试')

  loading.value = false
  // 预加载轮播图，避免切换时白屏
  banners.forEach((b) => {
    const im = new Image()
    im.src = b.img
  })
})
</script>

<style scoped>
.hero { max-width: 1200px; margin: 20px auto 0; padding: 0 20px; }
.hero :deep(.el-carousel) { border-radius: 22px; overflow: hidden; box-shadow: 0 16px 40px rgba(31, 93, 67, .16); }
.slide { width: 100%; height: 100%; background-size: cover; background-position: center; position: relative; }
.slide-mask { position: absolute; inset: 0; background: linear-gradient(90deg, rgba(16, 42, 30, .82) 0%, rgba(16, 42, 30, .45) 48%, rgba(16, 42, 30, .05) 100%); }
.slide-text { position: absolute; left: 56px; top: 50%; transform: translateY(-50%); color: #fff; max-width: 520px; }
.eyebrow { letter-spacing: 3px; font-size: 12px; opacity: .8; }
.slide-text h1 { font-size: 38px; margin: 10px 0 12px; letter-spacing: 1px; }
.slide-text p { font-size: 15px; opacity: .9; margin: 0 0 22px; line-height: 1.7; }

.stats { margin-top: 20px; display: flex; align-items: center; justify-content: space-around; padding: 18px 10px; }
.stat { display: flex; flex-direction: column; align-items: center; gap: 4px; }
.stat strong { font-size: 26px; color: var(--sg-green-dark); }
.stat span { font-size: 12px; color: var(--sg-muted); }
.divider { width: 1px; height: 34px; background: var(--sg-line); }

.cat-grid { display: grid; grid-template-columns: repeat(8, 1fr); gap: 14px; }
.cat-item { background: #fff; border: 1px solid var(--sg-line); border-radius: 16px; padding: 16px 6px 14px; display: flex; flex-direction: column; align-items: center; gap: 9px; cursor: pointer; transition: all .18s; }
.cat-item:hover { transform: translateY(-3px); border-color: var(--sg-green); box-shadow: 0 10px 22px rgba(31, 93, 67, .1); }
.cat-icon { width: 46px; height: 46px; border-radius: 14px; display: inline-flex; align-items: center; justify-content: center; }
.cat-name { font-size: 13px; }

.grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 18px; }
.sk-card { background: #fff; border: 1px solid var(--sg-line); border-radius: 16px; padding: 14px; }

@media (max-width: 960px) {
  .cat-grid { grid-template-columns: repeat(4, 1fr); }
  .grid { grid-template-columns: repeat(2, 1fr); }
  .slide-text { left: 28px; }
  .slide-text h1 { font-size: 26px; }
}
</style>
