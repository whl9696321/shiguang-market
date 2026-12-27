<template>
  <div class="page market">
    <div class="layout">
      <!-- 侧边栏：分类 -->
      <aside class="side panel">
        <div class="side-title">商品分类</div>
        <ul class="cats">
          <li :class="{ active: !q.category }" @click="setQuery({ category: undefined })">
            <el-icon><Goods /></el-icon> 全部
          </li>
          <li v-for="c in categories" :key="c.id" :class="{ active: String(q.category) === String(c.id) }" @click="setQuery({ category: c.id })">
            <i class="dot" :style="{ background: c.color }"></i> {{ c.name }}
          </li>
        </ul>
        <div class="side-tip">
          <el-icon><InfoFilled /></el-icon>
          <span>同校面交 · 当面验货更安心</span>
        </div>
      </aside>

      <!-- 主区 -->
      <section class="main" ref="mainRef">
        <div class="toolbar panel">
          <el-input v-model="keywordInput" placeholder="搜索：台灯、吉他、iPad…" clearable size="large" @keyup.enter="search" @clear="search">
            <template #prefix><el-icon><Search /></el-icon></template>
            <template #append><el-button type="primary" @click="search">搜索</el-button></template>
          </el-input>
          <el-radio-group :model-value="q.sort" @change="(v) => setQuery({ sort: v })">
            <el-radio-button value="new">最新</el-radio-button>
            <el-radio-button value="hot">最热</el-radio-button>
            <el-radio-button value="price_asc">价格↑</el-radio-button>
            <el-radio-button value="price_desc">价格↓</el-radio-button>
          </el-radio-group>
        </div>

        <div class="result-line">
          <span>共找到 <strong>{{ total }}</strong> 件商品</span>
          <el-tag v-if="q.keyword" closable round @close="clearKeyword">关键词：{{ q.keyword }}</el-tag>
        </div>

        <div v-loading="loading" class="grid">
          <ProductCard v-for="p in list" :key="p.id" :item="p" />
        </div>
        <div v-if="!loading && !list.length" class="empty">
          <el-empty :image-src="emptyImg" description="没有找到符合条件的宝贝，换个关键词试试～" />
        </div>

        <div class="pager" v-if="total > 0">
          <el-pagination background layout="prev, pager, next, total" :total="total" :page-size="12" :current-page="q.page" @current-change="onPageChange" />
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, watch, onMounted, onUnmounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import http from '../api/http'
import ProductCard from '../components/ProductCard.vue'
import emptyImg from '../assets/empty.svg'

const route = useRoute()
const router = useRouter()

const categories = ref([])
const list = ref([])
const total = ref(0)
const loading = ref(false)
const keywordInput = ref('')
const mainRef = ref(null)

// 竞态保护：自增序号，旧请求结果不得覆盖新结果
const reqSeq = ref(0)
// 搜索防抖定时器
let debounceTimer = null

function safePage(v) {
  const n = Number(v)
  return Number.isFinite(n) && n >= 1 ? Math.floor(n) : 1
}

const q = computed(() => ({
  keyword: route.query.keyword || '',
  category: route.query.category || '',
  sort: route.query.sort || 'new',
  page: safePage(route.query.page)
}))

function setQuery(patch, resetPage = true) {
  const next = { ...route.query, ...patch }
  if (resetPage) next.page = 1
  Object.keys(next).forEach((k) => (next[k] === undefined || next[k] === '' ? delete next[k] : null))
  router.push({ path: '/market', query: next })
}

function search() {
  if (debounceTimer) { clearTimeout(debounceTimer); debounceTimer = null }
  setQuery({ keyword: keywordInput.value.trim() || undefined })
}
function clearKeyword() {
  keywordInput.value = ''
  setQuery({ keyword: undefined })
}

function scrollToResults() {
  nextTick(() => {
    mainRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  })
}

function onPageChange(p) {
  setQuery({ page: p }, false)
  scrollToResults()
}

async function load() {
  const seq = ++reqSeq.value
  loading.value = true
  keywordInput.value = q.value.keyword
  try {
    const data = await http.get('/products', {
      params: { keyword: q.value.keyword, category: q.value.category, sort: q.value.sort, page: q.value.page, pageSize: 12 }
    })
    if (seq !== reqSeq.value) return // 旧请求，丢弃结果
    list.value = data.list || []
    total.value = data.total || 0
  } catch (e) {
    if (seq !== reqSeq.value) return
    ElMessage.error(e.message)
    list.value = []
    total.value = 0
  } finally {
    if (seq === reqSeq.value) loading.value = false
  }
}

// 分类只请求一次
onMounted(() => {
  http.get('/categories').then((d) => (categories.value = d.list || [])).catch(() => {})
})
onUnmounted(() => {
  reqSeq.value++
  if (debounceTimer) clearTimeout(debounceTimer)
})

watch(() => route.query, load, { immediate: true })

// 输入防抖自动搜索；Enter 与按钮走 search() 立即搜索
watch(keywordInput, (val) => {
  if (debounceTimer) clearTimeout(debounceTimer)
  debounceTimer = setTimeout(() => {
    if ((val || '').trim() !== q.value.keyword) search()
  }, 300)
})
</script>

<style scoped>
.layout { display: grid; grid-template-columns: 220px 1fr; gap: 20px; align-items: start; }
.side { padding: 16px 12px; position: sticky; top: 86px; }
.side-title { font-weight: 700; padding: 4px 10px 10px; font-size: 15px; }
.cats { list-style: none; margin: 0; padding: 0; }
.cats li { display: flex; align-items: center; gap: 8px; padding: 10px 12px; border-radius: 10px; cursor: pointer; font-size: 14px; color: #3b4a43; }
.cats li:hover { background: var(--sg-green-light); }
.cats li.active { background: var(--sg-green); color: #fff; font-weight: 600; }
.cats .dot { width: 8px; height: 8px; border-radius: 50%; display: inline-block; }
.side-tip { margin-top: 14px; padding: 10px 12px; border-radius: 10px; background: var(--sg-green-light); color: var(--sg-green-dark); font-size: 12px; display: flex; gap: 6px; align-items: flex-start; line-height: 1.5; }

.toolbar { padding: 14px 16px; display: flex; gap: 14px; align-items: center; flex-wrap: wrap; }
.toolbar .el-input { flex: 1; min-width: 260px; }
.result-line { display: flex; align-items: center; gap: 10px; color: var(--sg-muted); font-size: 13px; margin: 16px 2px 12px; }
.result-line strong { color: var(--sg-green-dark); }
.grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 18px; min-height: 200px; }
.empty { padding: 20px 0; }
.pager { display: flex; justify-content: center; margin-top: 26px; }
@media (max-width: 960px) {
  .layout { grid-template-columns: 1fr; }
  .side { position: static; }
  .grid { grid-template-columns: repeat(2, 1fr); }
}
</style>
