<template>
  <div class="page dash">
    <div class="section-head" style="margin-top: 4px">
      <h2>📊 平台数据看板 <span class="sub">Java 主后端聚合 · Java 统计服务直连 SQLite</span></h2>
      <div class="services">
        <span class="svc" :class="svcClass(status.backend)"><i></i>Java 主后端</span>
        <span class="svc" :class="svcClass(status.python)"><i></i>Python 推荐/图像</span>
        <span class="svc" :class="svcClass(status.java)"><i></i>Java 统计服务</span>
        <span class="svc" :class="svcClass(status.asm === 'ready' ? 'online' : 'offline')"><i></i>x86-64 汇编</span>
      </div>
    </div>

    <!-- 加载中骨架 -->
    <div v-if="loading" class="panel">
      <el-skeleton :rows="8" animated />
    </div>

    <!-- 请求失败 -->
    <div v-else-if="loadError" class="panel error-panel">
      <el-empty :image-size="70" :description="`数据加载失败：${loadError}`" />
      <el-button type="primary" round @click="loadData">重试</el-button>
    </div>

    <template v-else>
      <!-- 指标卡 -->
      <div class="stat-grid">
        <div v-for="s in statCards" :key="s.label" class="stat-card panel">
          <span class="icon" :style="{ background: s.bg, color: s.color }"><el-icon :size="20"><component :is="s.icon" /></el-icon></span>
          <div>
            <b>{{ s.value }}</b>
            <span>{{ s.label }}</span>
          </div>
        </div>
      </div>

      <div class="chart-grid">
        <div class="panel chart-card wide">
          <h3>近 7 日订单与成交额 <span class="muted">柱：订单数（笔） · 线：成交额（元，仅已完成）</span></h3>
          <el-empty v-if="!java" :image-size="60" description="Java 统计服务未启动，暂无图表数据" />
          <div v-else ref="lineRef" class="chart" style="height: 300px"></div>
        </div>
        <div class="panel chart-card">
          <h3>分类商品数分布</h3>
          <el-empty v-if="!java" :image-size="60" description="Java 统计服务未启动，暂无图表数据" />
          <div v-else ref="pieRef" class="chart" style="height: 300px"></div>
        </div>
        <div class="panel chart-card">
          <h3>价格区间分布</h3>
          <el-empty v-if="!java" :image-size="60" description="Java 统计服务未启动，暂无图表数据" />
          <div v-else ref="barRef" class="chart" style="height: 280px"></div>
        </div>
        <div class="panel chart-card">
          <h3>卖家信用榜 <span class="muted">Java 服务计算：100 + 完成×5 + 在架 − 取消×3</span></h3>
          <ul class="credit-list" v-if="creditTop.length">
            <li v-for="(c, i) in creditTop" :key="c.username">
              <span class="rank" :class="'r' + (i + 1)">{{ i + 1 }}</span>
              <div class="c-main">
                <div class="c-line"><b>{{ c.nickname }}</b><span class="muted">@{{ c.username }}</span><em>{{ c.credit }} 分</em></div>
                <div class="bar"><i :style="{ width: Math.min(100, (c.credit / 150) * 100) + '%' }"></i></div>
                <div class="muted small">在架 {{ c.listed }} · 完成 {{ c.completed }} · 取消 {{ c.cancelled }}</div>
              </div>
            </li>
          </ul>
          <el-empty v-else :image-size="60" description="暂无数据" />
        </div>
        <div class="panel chart-card wide">
          <h3>原始汇总（Java 本地 SQL / Java 统计服务）</h3>
          <div class="raw-grid">
            <div class="raw-card">
              <h4>Java 主后端 · 本地 SQL 统计</h4>
              <pre>{{ pretty(local) }}</pre>
            </div>
            <div class="raw-card">
              <h4>Java 统计服务 · /stats/overview</h4>
              <pre>{{ pretty(java?.totals) }}</pre>
            </div>
          </div>
        </div>
      </div>
      <p class="muted foot-note">数据生成时间：{{ generatedAt }} · 本页由 Vue3 + ECharts 渲染，接口 <code>GET /api/dashboard/overview</code>（Java 主后端聚合 Java 服务）</p>
    </template>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import * as echarts from 'echarts/core'
import { graphic } from 'echarts/core'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import { GridComponent, TooltipComponent, LegendComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { ElMessage } from 'element-plus'
import http from '../api/http'

echarts.use([BarChart, LineChart, PieChart, GridComponent, TooltipComponent, LegendComponent, CanvasRenderer])

const status = reactive({ backend: 'offline', python: 'offline', java: 'offline', asm: 'missing' })
const local = ref(null)
const java = ref(null)
const generatedAt = ref('')
const loading = ref(true)
const loadError = ref('')

const lineRef = ref(null)
const pieRef = ref(null)
const barRef = ref(null)
let charts = []
let ro = null

const creditTop = computed(() => java.value?.creditTop || [])

const statCards = computed(() => {
  const t = java.value?.totals || {}
  const l = local.value || {}
  const users = t.users ?? l.users ?? 0
  const products = t.products ?? l.products ?? 0
  const onSale = t.onSale ?? l.onSale ?? 0
  const orders = t.orders ?? l.orders ?? 0
  const completed = t.completed ?? l.completedOrders ?? 0
  const gmv = t.gmv ?? l.gmv ?? 0
  return [
    { label: '注册用户', value: users, icon: 'User', bg: '#e8f1ff', color: '#3b82f6' },
    { label: `商品总数（在售 ${onSale}）`, value: products, icon: 'Goods', bg: '#e9f5ee', color: '#2f7d5b' },
    { label: `订单总数（完成 ${completed}）`, value: orders, icon: 'Tickets', bg: '#fff3e0', color: '#e8a33d' },
    { label: '累计成交额（元）', value: `¥${gmv}`, icon: 'Wallet', bg: '#fde8ef', color: '#ec4899' },
    { label: '订单成交率', value: `${t.completionRate ?? 0}%`, icon: 'TrendCharts', bg: '#ede9fe', color: '#8b5cf6' },
    { label: '平均客单价（元）', value: `¥${t.avgPrice ?? 0}`, icon: 'PriceTag', bg: '#e0f5f2', color: '#14b8a6' }
  ]
})

function svcClass(v) {
  return v === 'online' || v === 'ready' ? 'online' : 'offline'
}
function pretty(obj) {
  return obj ? JSON.stringify(obj, null, 2) : '等待服务响应…'
}

function initCharts() {
  charts.forEach((c) => c.dispose())
  charts = []
  const j = java.value
  if (!j || !lineRef.value || !pieRef.value || !barRef.value) return

  // 1. 近 7 日
  const line = echarts.init(lineRef.value)
  const dates = j.daily.map((d) => d.date)
  line.setOption({
    tooltip: { trigger: 'axis' },
    legend: { data: ['订单数', '成交额(元)'], top: 0, right: 10, textStyle: { color: '#5b6a63', fontSize: 12 } },
    grid: { left: 40, right: 52, top: 40, bottom: 28 },
    xAxis: { type: 'category', data: dates, axisLine: { lineStyle: { color: '#c9d8cf' } }, axisLabel: { color: '#5b6a63' } },
    yAxis: [
      { type: 'value', name: '订单', minInterval: 1, splitLine: { lineStyle: { color: '#eef3ef' } }, axisLabel: { color: '#5b6a63' } },
      { type: 'value', name: '元', splitLine: { show: false }, axisLabel: { color: '#5b6a63' } }
    ],
    series: [
      { name: '订单数', type: 'bar', data: j.daily.map((d) => d.orders), barWidth: 26, itemStyle: { color: '#8dc0a2', borderRadius: [8, 8, 0, 0] } },
      {
        name: '成交额(元)', type: 'line', yAxisIndex: 1, smooth: true, symbolSize: 8,
        data: j.daily.map((d) => d.gmv),
        lineStyle: { color: '#2f7d5b', width: 3 }, itemStyle: { color: '#2f7d5b' },
        areaStyle: { color: new graphic.LinearGradient(0, 0, 0, 1, [{ offset: 0, color: 'rgba(47,125,91,.28)' }, { offset: 1, color: 'rgba(47,125,91,0)' }]) }
      }
    ]
  })

  // 2. 分类分布
  const pie = echarts.init(pieRef.value)
  const palette = ['#2f7d5b', '#3b82f6', '#f59e0b', '#ec4899', '#8b5cf6', '#14b8a6', '#f43f5e', '#64748b']
  pie.setOption({
    tooltip: { trigger: 'item', formatter: '{b}：{c} 件（{d}%）' },
    legend: { type: 'scroll', bottom: 0, textStyle: { fontSize: 11, color: '#5b6a63' } },
    color: palette,
    series: [{
      type: 'pie', radius: ['42%', '68%'], center: ['50%', '44%'], avoidLabelOverlap: true,
      itemStyle: { borderRadius: 6, borderColor: '#fff', borderWidth: 2 },
      label: { formatter: '{b}\n{c}件', fontSize: 11, color: '#40524a' },
      data: j.categories.map((c) => ({ name: c.name, value: c.count }))
    }]
  })

  // 3. 价格区间分布
  const bar = echarts.init(barRef.value)
  bar.setOption({
    tooltip: { trigger: 'axis' },
    grid: { left: 42, right: 20, top: 20, bottom: 30 },
    xAxis: { type: 'category', data: j.priceBands.map((b) => '¥' + b.band), axisLine: { lineStyle: { color: '#c9d8cf' } }, axisLabel: { color: '#5b6a63', fontSize: 11 } },
    yAxis: { type: 'value', minInterval: 1, splitLine: { lineStyle: { color: '#eef3ef' } }, axisLabel: { color: '#5b6a63' } },
    series: [{
      type: 'bar', barWidth: 30, data: j.priceBands.map((b) => b.count),
      itemStyle: { borderRadius: [8, 8, 0, 0], color: new graphic.LinearGradient(0, 0, 0, 1, [{ offset: 0, color: '#5aa27f' }, { offset: 1, color: '#bfdecb' }]) },
      label: { show: true, position: 'top', color: '#2f7d5b', fontWeight: 700 }
    }]
  })

  charts = [line, pie, bar]
}

function onResize() {
  charts.forEach((c) => c.resize())
}

function setupResize() {
  teardownResize()
  const containers = [lineRef.value, pieRef.value, barRef.value].filter(Boolean)
  if (!containers.length) return
  ro = new ResizeObserver(() => {
    containers.forEach((el) => echarts.getInstanceByDom(el)?.resize())
  })
  containers.forEach((el) => ro.observe(el))
}

function teardownResize() {
  if (ro) {
    ro.disconnect()
    ro = null
  }
}

async function loadData() {
  loading.value = true
  loadError.value = ''
  charts.forEach((c) => c.dispose())
  charts = []
  teardownResize()
  try {
    const [st, ov] = await Promise.all([http.get('/services/status'), http.get('/dashboard/overview')])
    Object.assign(status, st)
    local.value = ov.local
    java.value = ov.java
    generatedAt.value = ov.generatedAt
    if (!ov.java) ElMessage.warning('Java 统计服务未启动，部分图表暂无数据（可运行 java-service 启动）')
    // 先结束骨架屏，让图表容器真正渲染出来，再初始化 ECharts
    loading.value = false
    await nextTick()
    try {
      initCharts()
      setupResize()
    } catch (chartErr) {
      console.error('[dashboard] 图表渲染失败', chartErr)
      ElMessage.warning(`图表渲染失败：${chartErr?.message || chartErr}`)
    }
  } catch (e) {
    loadError.value = e.message
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  window.addEventListener('resize', onResize)
  loadData()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  teardownResize()
  charts.forEach((c) => c.dispose())
  charts = []
})
</script>

<style scoped>
.services { display: flex; gap: 8px; flex-wrap: wrap; }
.svc { display: inline-flex; align-items: center; gap: 6px; font-size: 12px; padding: 4px 10px; border-radius: 999px; border: 1px solid var(--sg-line); background: #fff; color: #5b6a63; }
.svc i { width: 7px; height: 7px; border-radius: 50%; background: #c0cbc5; }
.svc.online i { background: #3fbd7e; box-shadow: 0 0 0 3px rgba(63, 189, 126, .18); }
.svc.offline i { background: #e06a5a; }

.stat-grid { display: grid; grid-template-columns: repeat(6, 1fr); gap: 14px; }
.stat-card { padding: 16px; display: flex; align-items: center; gap: 12px; }
.stat-card .icon { width: 42px; height: 42px; border-radius: 12px; display: inline-flex; align-items: center; justify-content: center; flex: none; }
.stat-card b { display: block; font-size: 22px; color: #1f2d27; line-height: 1.2; }
.stat-card span { font-size: 12px; color: var(--sg-muted); }

.chart-grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 16px; margin-top: 16px; }
.chart-card { padding: 16px 18px; }
.chart-card.wide { grid-column: span 2; }
.chart-card h3 { margin: 0 0 10px; font-size: 15px; }
.chart-card h3 .muted { font-size: 12px; font-weight: 400; margin-left: 6px; }
.error-panel { padding: 30px 18px; display: flex; flex-direction: column; align-items: center; gap: 12px; }

.credit-list { list-style: none; margin: 4px 0 0; padding: 0; display: flex; flex-direction: column; gap: 14px; }
.credit-list li { display: flex; gap: 12px; align-items: center; }
.rank { width: 28px; height: 28px; border-radius: 50%; background: #eef3ef; color: #5b6a63; display: inline-flex; align-items: center; justify-content: center; font-weight: 700; flex: none; }
.rank.r1 { background: #ffe9b8; color: #b07a10; }
.rank.r2 { background: #e6ebf5; color: #566789; }
.rank.r3 { background: #f6e0d0; color: #9a5b2c; }
.c-main { flex: 1; }
.c-line { display: flex; align-items: baseline; gap: 6px; }
.c-line em { margin-left: auto; font-style: normal; font-weight: 700; color: var(--sg-green-dark); }
.c-line .muted { font-size: 12px; }
.bar { height: 7px; background: #eef3ef; border-radius: 999px; margin: 5px 0 3px; overflow: hidden; }
.bar i { display: block; height: 100%; border-radius: 999px; background: linear-gradient(90deg, #5aa27f, #2f7d5b); }
.small { font-size: 11px; }

.raw-grid { grid-template-columns: 1fr 1fr; gap: 14px; display: grid; }
.raw-card { background: #f7faf8; border: 1px solid var(--sg-line); border-radius: 10px; padding: 10px 14px; }
.raw-card h4 { margin: 0 0 6px; font-size: 12px; color: var(--sg-green-dark); font-weight: 600; }
.raw-card pre { margin: 0; font-size: 11.5px; line-height: 1.6; color: #4b5b53; overflow-x: auto; font-family: Consolas, 'Courier New', monospace; }
.foot-note { font-size: 12px; margin-top: 14px; }
.foot-note code { background: #eef3ef; padding: 1px 6px; border-radius: 4px; }

@media (max-width: 1100px) {
  .stat-grid { grid-template-columns: repeat(3, 1fr); }
  .chart-grid { grid-template-columns: 1fr; }
  .chart-card.wide { grid-column: span 1; }
  .raw-grid { grid-template-columns: 1fr; }
}
</style>
