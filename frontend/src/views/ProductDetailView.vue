<template>
  <!-- 加载骨架 -->
  <div v-if="loading" class="page">
    <el-skeleton :rows="8" animated />
  </div>

  <!-- 错误态：商品不存在 / 加载失败 -->
  <div v-else-if="loadError" class="page">
    <el-empty :image-src="emptyImg" :description="loadError || '商品不存在或已下架，请返回市场看看其他宝贝～'">
      <el-button type="primary" round @click="load">重新加载</el-button>
      <el-button round @click="router.push('/market')">返回市场</el-button>
    </el-empty>
  </div>

  <div v-else-if="product" class="page">
    <el-breadcrumb separator="/" class="crumb">
      <el-breadcrumb-item :to="{ path: '/' }">首页</el-breadcrumb-item>
      <el-breadcrumb-item :to="{ path: '/market' }">逛市场</el-breadcrumb-item>
      <el-breadcrumb-item>{{ product.title.slice(0, 12) }}…</el-breadcrumb-item>
    </el-breadcrumb>

    <div class="detail panel">
      <!-- 左侧图片画廊 -->
      <div class="gallery">
        <div class="main-img">
          <img :src="activeImg" :alt="product.title" @error="onImgError" />
          <span class="img-count">{{ activeIdx + 1 }} / {{ product.images.length }}</span>
        </div>
        <div class="thumbs">
          <button
            v-for="(u, i) in product.images"
            :key="u"
            type="button"
            class="thumb"
            :class="{ active: i === activeIdx }"
            :aria-label="`查看第 ${i + 1} 张图片`"
            :aria-pressed="i === activeIdx"
            @click="activeIdx = i"
            @keydown.enter="activeIdx = i"
            @keydown.space.prevent="activeIdx = i"
          >
            <img :src="u" :alt="`图 ${i + 1}`" @error="onImgError" />
          </button>
        </div>
      </div>

      <!-- 右侧信息 -->
      <div class="info">
        <div class="tags">
          <span class="tag-soft">{{ product.category_name }}</span>
          <span class="tag-gray">{{ product.cond }}</span>
          <span class="tag-status" :class="product.status">{{ statusText[product.status] }}</span>
        </div>
        <h1>{{ product.title }}</h1>

        <div class="price-box">
          <div class="price-main">
            <span class="price big"><small>¥</small>{{ formatPrice(product.price) }}</span>
            <span v-if="product.original_price" class="price-origin">原价 ¥{{ formatPrice(product.original_price) }}</span>
          </div>
          <div v-if="product.original_price > product.price" class="save">
            省 ¥{{ formatPrice(product.original_price - product.price) }} · {{ (product.price / product.original_price * 10).toFixed(1) }} 折
          </div>
        </div>

        <div class="meta-row">
          <span><el-icon><View /></el-icon> {{ product.views }} 次浏览</span>
          <span><el-icon><Star /></el-icon> {{ product.favorite_count }} 人收藏</span>
          <span><el-icon><Location /></el-icon> {{ product.location }}</span>
          <span><el-icon><Clock /></el-icon> {{ product.created_at }}</span>
        </div>

        <div v-if="product.theme_color" class="theme-row">
          <span class="swatch" :style="{ background: product.theme_color }"></span>
          <span>主色调 <b>{{ product.theme_color }}</b></span>
          <span class="muted">· Python 图像服务自动提取</span>
        </div>

        <div class="actions">
          <el-button size="large" round :loading="favLoading" :type="isFavorited ? 'warning' : 'default'" @click="toggleFavorite">
            <el-icon><StarFilled v-if="isFavorited" /><Star v-else /></el-icon>
            <span style="margin-left: 6px">{{ isFavorited ? '已收藏' : '收藏' }}</span>
          </el-button>
          <el-button type="primary" size="large" round :loading="buying" :disabled="product.status !== 'on_sale' || isMine" @click="buy">
            {{ isMine ? '这是我发布的商品' : product.status === 'on_sale' ? '立即购买' : statusText[product.status] }}
          </el-button>
        </div>

        <div class="asm-card">
          <div class="asm-left">
            <el-icon :size="22"><Cpu /></el-icon>
            <div>
              <b>x86-64 汇编价格校验码</b>
              <div class="muted small">由 64 位原生汇编程序 verify.exe 计算</div>
            </div>
          </div>
          <div class="asm-right">
            <template v-if="verify">
              <div class="code">{{ verify.code }}</div>
              <div class="muted small">{{ verify.engine }} · {{ verify.price }} 元</div>
            </template>
            <el-button v-else :loading="verifyLoading" round @click="genVerify">生成校验码</el-button>
          </div>
        </div>
      </div>
    </div>

    <!-- 下方：描述 + 留言 / 卖家卡片 -->
    <div class="lower">
      <div class="left-col">
        <div class="panel block">
          <h3>宝贝描述</h3>
          <p class="desc">{{ product.description }}</p>
        </div>

        <div class="panel block">
          <h3>留言 <span class="muted count">{{ messages.length }}</span></h3>
          <div v-if="messages.length" class="msgs">
            <div v-for="m in messages" :key="m.id" class="msg">
              <span class="ava">{{ (m.nickname || '拾').slice(0, 1) }}</span>
              <div class="msg-body">
                <div class="msg-top"><b>{{ m.nickname }}</b><span class="muted">{{ m.created_at }}</span></div>
                <p>{{ m.content }}</p>
              </div>
            </div>
          </div>
          <el-empty v-else :image-size="68" description="还没有留言，来问两句吧～" />
          <div class="msg-input">
            <el-input v-model="msgInput" placeholder="想问点什么？比如：能小刀吗 / 还在吗？" maxlength="300" show-word-limit @keyup.enter="sendMessage" />
            <el-button type="primary" :loading="msgSending" @click="sendMessage">发送</el-button>
          </div>
        </div>
      </div>

      <aside class="right-col">
        <div class="panel block seller-card">
          <div class="seller-head">
            <img :src="defaultAvatar" class="sava" alt="avatar" />
            <div>
              <b>{{ seller.nickname }}</b>
              <div class="muted">{{ seller.campus }} · {{ (seller.created_at || '').slice(0, 10) }} 加入</div>
            </div>
          </div>
          <p class="bio">{{ seller.bio }}</p>
          <div class="seller-stats">
            <div><b>{{ sellerStats.onSale }}</b><span>在售</span></div>
            <div><b>{{ sellerStats.sold }}</b><span>已售</span></div>
          </div>
        </div>
      </aside>
    </div>

    <!-- 相似推荐 -->
    <div class="section-head">
      <h2>猜你喜欢
        <span class="sub">{{ similarSource === 'python-recommend' ? 'Python 推荐服务：同类目 + 描述相似 + 价格相近 + 浏览行为' : '同类目热销' }}</span>
      </h2>
    </div>
    <div v-if="similar.length" class="similar-grid">
      <ProductCard v-for="p in similar" :key="p.id" :item="p" show-reason />
    </div>
    <el-empty v-else :image-src="emptyImg" :image-size="80" description="暂时没有相似推荐" />

    <!-- 支付方式选择弹窗 -->
    <el-dialog v-model="payMethodVisible" title="选择支付方式" width="400px" align-center>
      <div class="pay-methods">
        <button
          type="button"
          class="pm-card"
          :class="{ active: payMethod === 'wechat' }"
          @click="payMethod = 'wechat'"
        >
          <span class="pm-icon wechat">微</span>
          <span class="pm-info">
            <b>微信支付</b>
            <span class="muted small">推荐使用微信扫码付款</span>
          </span>
          <el-icon v-if="payMethod === 'wechat'" class="pm-check"><CircleCheckFilled /></el-icon>
        </button>
        <button
          type="button"
          class="pm-card"
          :class="{ active: payMethod === 'alipay' }"
          @click="payMethod = 'alipay'"
        >
          <span class="pm-icon alipay">支</span>
          <span class="pm-info">
            <b>支付宝</b>
            <span class="muted small">使用支付宝扫码付款</span>
          </span>
          <el-icon v-if="payMethod === 'alipay'" class="pm-check"><CircleCheckFilled /></el-icon>
        </button>
      </div>
      <template #footer>
        <el-button @click="payMethodVisible = false">再想想</el-button>
        <el-button type="primary" :loading="buying" @click="createOrder">确认下单</el-button>
      </template>
    </el-dialog>

    <!-- 扫码支付弹窗 -->
    <el-dialog
      v-model="payDialogVisible"
      width="420px"
      :close-on-click-modal="false"
      align-center
      @closed="onPayDialogClosed"
    >
      <PaymentDialog
        v-if="paymentData"
        :payment="paymentData"
        @expired="onPayExpired"
        @go-profile="goProfile"
        @browse="goBrowse"
      />
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, ref, watch, onUnmounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { CircleCheckFilled } from '@element-plus/icons-vue'
import http from '../api/http'
import { useUserStore } from '../stores/user'
import ProductCard from '../components/ProductCard.vue'
import PaymentDialog from '../components/PaymentDialog.vue'
import emptyImg from '../assets/empty.svg'
import defaultAvatar from '../assets/default-avatar.svg'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const product = ref(null)
const seller = ref(null)
const sellerStats = ref({ onSale: 0, sold: 0 })
const isFavorited = ref(false)
const activeIdx = ref(0)
const messages = ref([])
const msgInput = ref('')
const msgSending = ref(false)
const similar = ref([])
const similarSource = ref('')
const verify = ref(null)
const verifyLoading = ref(false)
const buying = ref(false)
const favLoading = ref(false)
const loading = ref(true)
const loadError = ref('')
const payMethodVisible = ref(false)
const payMethod = ref('wechat')
const payDialogVisible = ref(false)
const paymentData = ref(null)

// 竞态保护：自增序号，旧请求晚到不得覆盖新状态
const reqSeq = ref(0)

const statusText = { on_sale: '在售', reserved: '已预订', sold: '已售出' }
const activeImg = computed(() => product.value?.images?.[activeIdx.value] || product.value?.cover || emptyImg)
const isMine = computed(() => !!(userStore.user && product.value && userStore.user.id === product.value.user_id))

function formatPrice(v) {
  const n = Number(v || 0)
  return Number.isInteger(n) ? n : n.toFixed(2)
}

function onImgError(e) {
  const el = e.target
  if (el.src !== emptyImg) el.src = emptyImg
}

async function loadMessages(seq) {
  try {
    const d = await http.get(`/products/${route.params.id}/messages`)
    if (seq !== reqSeq.value) return
    messages.value = d.list || []
  } catch {
    if (seq === reqSeq.value) messages.value = []
  }
}

async function loadSimilar(seq) {
  // 相似推荐失败静默降级，不弹全局错误
  try {
    const d = await http.get(`/products/${route.params.id}/similar`)
    if (seq !== reqSeq.value) return
    similar.value = d.list || []
    similarSource.value = d.source || ''
  } catch {
    if (seq === reqSeq.value) {
      similar.value = []
      similarSource.value = ''
    }
  }
}

async function load() {
  const seq = ++reqSeq.value
  loading.value = true
  loadError.value = ''
  // 切换商品时重置全部状态
  product.value = null
  seller.value = null
  sellerStats.value = { onSale: 0, sold: 0 }
  isFavorited.value = false
  activeIdx.value = 0
  messages.value = []
  similar.value = []
  similarSource.value = ''
  verify.value = null
  msgInput.value = ''
  try {
    const data = await http.get(`/products/${route.params.id}`)
    if (seq !== reqSeq.value) return
    product.value = data.product
    seller.value = data.seller
    sellerStats.value = data.sellerStats || { onSale: 0, sold: 0 }
    isFavorited.value = !!data.isFavorited
    loadMessages(seq)
    loadSimilar(seq)
  } catch (e) {
    if (seq !== reqSeq.value) return
    loadError.value = e.message
    ElMessage.error(e.message)
  } finally {
    if (seq === reqSeq.value) loading.value = false
  }
}

watch(() => route.params.id, (id) => id && load(), { immediate: true })
onUnmounted(() => { reqSeq.value++ })

function goLogin() {
  ElMessage.warning('请先登录')
  router.push({ path: '/login', query: { redirect: route.fullPath } })
}

async function toggleFavorite() {
  if (!userStore.isLogin) return goLogin()
  favLoading.value = true
  try {
    const d = await http.post(`/products/${product.value.id}/favorite`)
    isFavorited.value = !!d.favorited
    product.value.favorite_count = Math.max(0, (Number(product.value.favorite_count) || 0) + (d.favorited ? 1 : -1))
    ElMessage.success(d.favorited ? '已加入收藏' : '已取消收藏')
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    favLoading.value = false
  }
}

function buy() {
  if (!userStore.isLogin) return goLogin()
  if (buying.value) return // 防止重复点击
  payMethod.value = 'wechat'
  payMethodVisible.value = true
}

async function createOrder() {
  if (buying.value) return
  buying.value = true
  try {
    const d = await http.post('/orders', {
      product_id: product.value.id,
      pay_method: payMethod.value
    })
    paymentData.value = d.payment
    payMethodVisible.value = false
    payDialogVisible.value = true
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    buying.value = false
  }
}

// 支付弹窗关闭后刷新商品状态（预订/在售/已售出等）
function onPayDialogClosed() {
  paymentData.value = null
  load()
}

// 支付过期或取消后，商品已重新上架，刷新详情页
function onPayExpired() {
  load()
}

function goProfile() {
  payDialogVisible.value = false
  router.push({ path: '/me', query: { tab: 'buyer' } })
}

function goBrowse() {
  payDialogVisible.value = false
  router.push('/market')
}

async function sendMessage() {
  if (!userStore.isLogin) return goLogin()
  const content = msgInput.value.trim()
  if (!content) {
    ElMessage.warning('留言内容不能为空')
    return
  }
  msgSending.value = true
  try {
    const d = await http.post(`/products/${product.value.id}/messages`, { content })
    messages.value.push(d.message)
    msgInput.value = ''
    ElMessage.success('留言成功')
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    msgSending.value = false
  }
}

async function genVerify() {
  verifyLoading.value = true
  const seq = reqSeq.value
  try {
    verify.value = await http.get('/asm/verify', { params: { price: product.value.price } })
  } catch (e) {
    if (seq === reqSeq.value) ElMessage.error(e.message)
  } finally {
    if (seq === reqSeq.value) verifyLoading.value = false
  }
}
</script>

<style scoped>
.crumb { margin-bottom: 16px; }
.detail { display: grid; grid-template-columns: 500px 1fr; gap: 28px; padding: 22px; }
.gallery .main-img { position: relative; border-radius: 14px; overflow: hidden; background: #eef2ee; aspect-ratio: 4 / 3; }
.gallery .main-img img { width: 100%; height: 100%; object-fit: cover; }
.img-count { position: absolute; right: 12px; bottom: 12px; background: rgba(0, 0, 0, .55); color: #fff; font-size: 12px; padding: 2px 9px; border-radius: 999px; }
.thumbs { display: flex; gap: 10px; margin-top: 12px; flex-wrap: wrap; }
.thumb { width: 76px; height: 58px; border-radius: 9px; overflow: hidden; cursor: pointer; border: 2px solid transparent; opacity: .75; appearance: none; padding: 0; background: transparent; font: inherit; }
.thumb.active { border-color: var(--sg-green); opacity: 1; }
.thumb img { width: 100%; height: 100%; object-fit: cover; }

.info h1 { font-size: 24px; margin: 12px 0 12px; line-height: 1.4; }
.tags { display: flex; gap: 8px; flex-wrap: wrap; }
.tag-gray { background: #f0f3f1; color: #5b6a63; padding: 2px 10px; border-radius: 999px; font-size: 12px; }
.tag-status { padding: 2px 10px; border-radius: 999px; font-size: 12px; color: #fff; }
.tag-status.on_sale { background: #3f9d6e; }
.tag-status.reserved { background: #e8a33d; }
.tag-status.sold { background: #7b8a82; }

.price-box { margin: 14px 0 6px; background: linear-gradient(90deg, #fff5ef, #fffaf7); border-radius: 12px; padding: 12px 16px; display: flex; align-items: center; justify-content: space-between; }
.price.big { font-size: 34px; }
.save { color: #d9482b; font-size: 12px; background: #ffece4; padding: 4px 10px; border-radius: 999px; }

.meta-row { display: flex; flex-wrap: wrap; gap: 18px; color: var(--sg-muted); font-size: 13px; margin: 12px 0 10px; }
.meta-row span { display: inline-flex; align-items: center; gap: 4px; }

.theme-row { display: flex; align-items: center; gap: 8px; font-size: 13px; margin-bottom: 12px; }
.swatch { width: 18px; height: 18px; border-radius: 6px; border: 2px solid #fff; box-shadow: 0 0 0 1px var(--sg-line); display: inline-block; }

.actions { display: flex; gap: 12px; margin: 14px 0; }
.actions .el-button { min-width: 130px; }

.pay-methods { display: flex; flex-direction: column; gap: 12px; }
.pm-card {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  padding: 14px 16px;
  background: #fff;
  border: 1.5px solid var(--sg-line);
  border-radius: 14px;
  cursor: pointer;
  font: inherit;
  text-align: left;
  transition: border-color .15s, background .15s;
}
.pm-card.active { border-color: var(--sg-green); background: var(--sg-green-light); }
.pm-icon {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 18px;
  flex: none;
}
.pm-icon.wechat { background: var(--sg-green); color: #fff; }
.pm-icon.alipay { background: #1d5f9e; color: #fff; }
.pm-info { flex: 1; display: flex; flex-direction: column; gap: 3px; }
.pm-info b { font-size: 15px; }
.pm-check { color: var(--sg-green); font-size: 20px; }

.asm-card { display: flex; align-items: center; justify-content: space-between; gap: 12px; background: #f2f7ff; border: 1px dashed #b9d2f5; border-radius: 12px; padding: 12px 14px; }
.asm-left { display: flex; gap: 10px; align-items: center; color: #2b5f9e; }
.asm-left b { font-size: 13px; }
.small { font-size: 12px; }
.code { font-family: Consolas, 'Courier New', monospace; font-weight: 800; font-size: 20px; color: #1d4f8b; letter-spacing: 1px; }

.lower { display: grid; grid-template-columns: 1fr 300px; gap: 20px; margin-top: 20px; align-items: start; }
.block { padding: 18px 20px; }
.block h3 { margin: 0 0 12px; font-size: 17px; }
.count { font-size: 13px; font-weight: 400; }
.desc { line-height: 1.9; color: #3d4c45; margin: 0; white-space: pre-wrap; }

.msgs { display: flex; flex-direction: column; gap: 14px; }
.msg { display: flex; gap: 10px; }
.ava { width: 34px; height: 34px; border-radius: 50%; background: var(--sg-green-light); color: var(--sg-green-dark); display: inline-flex; align-items: center; justify-content: center; font-weight: 700; flex: none; }
.msg-body { flex: 1; background: #f6f9f7; border-radius: 10px; padding: 8px 12px; }
.msg-top { display: flex; justify-content: space-between; font-size: 12px; margin-bottom: 4px; }
.msg-body p { margin: 0; font-size: 14px; line-height: 1.6; }
.msg-input { display: flex; gap: 10px; margin-top: 16px; }

.seller-card .seller-head { display: flex; gap: 12px; align-items: center; }
.sava { width: 48px; height: 48px; border-radius: 50%; }
.bio { color: #55645d; font-size: 13px; line-height: 1.7; margin: 12px 0; }
.seller-stats { display: flex; border-top: 1px dashed var(--sg-line); padding-top: 12px; }
.seller-stats div { flex: 1; display: flex; flex-direction: column; align-items: center; }
.seller-stats b { font-size: 20px; color: var(--sg-green-dark); }
.seller-stats span { font-size: 12px; color: var(--sg-muted); }

.similar-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 18px; }
@media (max-width: 960px) {
  .detail { grid-template-columns: 1fr; }
  .lower { grid-template-columns: 1fr; }
  .similar-grid { grid-template-columns: repeat(2, 1fr); }
}
</style>
