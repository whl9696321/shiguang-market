<template>
  <div class="page">
    <!-- 初始加载骨架 -->
    <div v-if="booting" class="panel" style="padding: 22px">
      <el-skeleton :rows="6" animated />
    </div>

    <template v-else>
      <!-- 用户信息卡 -->
      <div class="profile-head panel">
        <img :src="avatarSrc" class="avatar" alt="avatar" @error="onAvatarError" />
        <div class="who">
          <h2>{{ user?.nickname || '…' }} <span class="muted">@{{ user?.username }}</span></h2>
          <p><el-icon><Location /></el-icon> {{ user?.campus || '—' }} <span class="dot-sep">·</span> {{ user?.bio || '—' }}</p>
        </div>
        <div class="chips">
          <div class="chip"><b>{{ stats.listed }}</b><span>发布</span></div>
          <div class="chip"><b>{{ stats.onSale }}</b><span>在售</span></div>
          <div class="chip"><b>{{ stats.bought }}</b><span>买到</span></div>
          <div class="chip"><b>{{ stats.sold }}</b><span>卖出</span></div>
          <div class="chip"><b>{{ stats.favorites }}</b><span>收藏</span></div>
        </div>
        <el-button size="small" round plain class="edit-btn" @click="openEdit">编辑资料</el-button>
      </div>

      <div class="panel tabs-card">
        <el-tabs v-model="tab" @tab-change="onTab">
          <!-- 我的发布 -->
          <el-tab-pane :label="`我的发布 (${listed.length})`" name="listed">
            <div class="table-scroll">
              <el-table :data="listed" v-loading="loading.listed" style="width: 100%" empty-text="还没有发布过宝贝，去发布第一件吧～">
                <el-table-column label="商品" min-width="300">
                  <template #default="{ row }">
                    <div class="p-cell" @click="router.push(`/product/${row.id}`)">
                      <img :src="row.cover" class="p-cover" alt="" />
                      <div>
                        <div class="p-title ellipsis-1">{{ row.title }}</div>
                        <div class="muted small">{{ row.category_name }} · {{ row.cond }} · {{ row.created_at?.slice(0, 10) }}</div>
                      </div>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column label="价格" width="110">
                  <template #default="{ row }"><span class="price"><small>¥</small>{{ row.price }}</span></template>
                </el-table-column>
                <el-table-column label="状态" width="100">
                  <template #default="{ row }">
                    <el-tag :type="statusType[row.status]" effect="light" round size="small">{{ statusText[row.status] }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="views" label="浏览" width="70" />
                <el-table-column label="操作" width="220" fixed="right">
                  <template #default="{ row }">
                    <el-button size="small" round @click="router.push(`/product/${row.id}`)">查看</el-button>
                    <el-button v-if="row.status === 'on_sale'" size="small" round type="warning" plain @click="setStatus(row, 'sold')">标记已售</el-button>
                    <el-button v-else-if="row.status === 'sold'" size="small" round type="success" plain @click="setStatus(row, 'on_sale')">重新上架</el-button>
                    <el-button size="small" round type="danger" plain @click="removeProduct(row)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-tab-pane>

          <!-- 我买到的 -->
          <el-tab-pane :label="`我买到的 (${buyOrders.length})`" name="buyer">
            <div class="table-scroll">
              <el-table :data="buyOrders" v-loading="loading.buyer" style="width: 100%" empty-text="还没有买过东西">
                <el-table-column label="商品" min-width="280">
                  <template #default="{ row }">
                    <div class="p-cell" @click="router.push(`/product/${row.product_id}`)">
                      <img :src="row.cover" class="p-cover" alt="" />
                      <div>
                        <div class="p-title ellipsis-1">{{ row.product_title }}</div>
                        <div class="muted small">卖家：{{ row.seller_nickname }} · {{ row.created_at }}</div>
                      </div>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column label="价格" width="100"><template #default="{ row }"><span class="price">¥{{ row.price }}</span></template></el-table-column>
                <el-table-column label="状态" width="130">
                  <template #default="{ row }">
                    <el-tag :type="orderType[displayStatus(row)]" round size="small">{{ orderText[displayStatus(row)] }}</el-tag>
                    <div v-if="row.status === 'pending_payment' && !isClosed(row)" class="countdown" :class="{ expired: remainingSeconds(row) <= 0 }">
                      <el-icon><Clock /></el-icon> {{ fmtCountdown(remainingSeconds(row)) }}
                      <span v-if="methodText(row)" class="muted"> · {{ methodText(row) }}</span>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="230" fixed="right">
                  <template #default="{ row }">
                    <template v-if="row.status === 'pending_payment' && !isClosed(row)">
                      <el-button size="small" type="primary" round @click="goPay(row)">去支付</el-button>
                      <el-button size="small" round @click="orderAction(row, 'cancel')">取消订单</el-button>
                    </template>
                    <template v-else-if="row.status === 'pending'">
                      <el-button size="small" type="primary" round @click="orderAction(row, 'complete')">确认收货</el-button>
                      <el-button size="small" round @click="orderAction(row, 'cancel')">取消</el-button>
                    </template>
                    <span v-else class="muted small">—</span>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-tab-pane>

          <!-- 我卖出的 -->
          <el-tab-pane :label="`我卖出的 (${sellOrders.length})`" name="seller">
            <div class="table-scroll">
              <el-table :data="sellOrders" v-loading="loading.seller" style="width: 100%" empty-text="还没有卖出记录">
                <el-table-column label="商品" min-width="280">
                  <template #default="{ row }">
                    <div class="p-cell" @click="router.push(`/product/${row.product_id}`)">
                      <img :src="row.cover" class="p-cover" alt="" />
                      <div>
                        <div class="p-title ellipsis-1">{{ row.product_title }}</div>
                        <div class="muted small">买家：{{ row.buyer_nickname }} · {{ row.created_at }}</div>
                      </div>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column label="价格" width="100"><template #default="{ row }"><span class="price">¥{{ row.price }}</span></template></el-table-column>
                <el-table-column label="状态" width="130">
                  <template #default="{ row }">
                    <el-tag :type="orderType[displayStatus(row)]" round size="small">{{ orderText[displayStatus(row)] }}</el-tag>
                    <div v-if="row.status === 'pending_payment' && !isClosed(row)" class="countdown" :class="{ expired: remainingSeconds(row) <= 0 }">
                      <el-icon><Clock /></el-icon> {{ fmtCountdown(remainingSeconds(row)) }}
                    </div>
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="140" fixed="right">
                  <template #default="{ row }">
                    <el-button v-if="(row.status === 'pending_payment' && !isClosed(row)) || row.status === 'pending'" size="small" round @click="orderAction(row, 'cancel')">取消订单</el-button>
                    <span v-else class="muted small">—</span>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-tab-pane>

          <!-- 我的收藏 -->
          <el-tab-pane :label="`我的收藏 (${favs.length})`" name="fav">
            <div v-if="favs.length" class="grid">
              <ProductCard v-for="p in favs" :key="p.id" :item="p" />
            </div>
            <el-empty v-else :image-src="emptyImg" description="还没有收藏，去逛逛市场吧" />
          </el-tab-pane>
        </el-tabs>
      </div>
    </template>

    <!-- 编辑资料弹窗 -->
    <el-dialog v-model="editVisible" title="编辑资料" width="420px">
      <el-form ref="editRef" :model="editForm" :rules="editRules" label-position="top">
        <el-form-item label="昵称" prop="nickname">
          <el-input v-model="editForm.nickname" maxlength="24" show-word-limit placeholder="别人看到的名字" />
        </el-form-item>
        <el-form-item label="校区" prop="campus">
          <el-select v-model="editForm.campus" style="width: 100%">
            <el-option label="东校区" value="东校区" />
            <el-option label="西校区" value="西校区" />
            <el-option label="南校区" value="南校区" />
          </el-select>
        </el-form-item>
        <el-form-item label="简介" prop="bio">
          <el-input v-model="editForm.bio" type="textarea" :rows="3" maxlength="120" show-word-limit placeholder="介绍一下自己吧" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="editSaving" @click="saveProfile">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '../api/http'
import { useUserStore } from '../stores/user'
import ProductCard from '../components/ProductCard.vue'
import defaultAvatar from '../assets/default-avatar.svg'
import emptyImg from '../assets/empty.svg'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const user = ref(userStore.user)
const stats = ref({ listed: 0, onSale: 0, bought: 0, sold: 0, favorites: 0 })

const validTabs = ['listed', 'buyer', 'seller', 'fav']
const initialTab = validTabs.includes(route.query.tab) ? route.query.tab : 'listed'

const tab = ref(initialTab)
const listed = ref([])
const buyOrders = ref([])
const sellOrders = ref([])
const favs = ref([])
const loading = reactive({ listed: false, buyer: false, seller: false, fav: false })
const loaded = reactive({ listed: false, buyer: false, seller: false, fav: false })
const booting = ref(true)

const statusText = { on_sale: '在售', reserved: '已被预订', sold: '已售出' }
const statusType = { on_sale: 'success', reserved: 'warning', sold: 'info' }
const orderText = { pending_payment: '待支付', pending: '待确认收货', completed: '已完成', cancelled: '已取消' }
const orderType = { pending_payment: 'danger', pending: 'warning', completed: 'success', cancelled: 'info' }
const payMethodText = { wechat: '微信支付', alipay: '支付宝' }

function methodText(row) {
  return payMethodText[row.pay_method || row.payment_provider] || ''
}

// 支付记录已过期/关闭（极端情况下订单状态可能仍为 pending_payment）
function isClosed(row) {
  return row.payment_status === 'expired' || row.payment_status === 'closed'
}

// 展示状态：以 row.status 为主；支付记录已 expired/closed 时兜底按“已取消”显示
function displayStatus(row) {
  if (row.status === 'pending_payment' && isClosed(row)) return 'cancelled'
  return row.status
}

/* ---------- 支付倒计时与待支付轮询 ---------- */
const now = ref(Date.now())
let secondTimer = null
let expireTimer = null
let pollTimer = null

function remainingSeconds(row) {
  if (row.status !== 'pending_payment' || isClosed(row) || !row.payment_expires_at) return 0
  return Math.max(0, Math.ceil((row.payment_expires_at - now.value) / 1000))
}

function fmtCountdown(sec) {
  const m = Math.floor(sec / 60)
  const s = sec % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
}

function hasPendingPayment(rows) {
  return rows.some((r) => r.status === 'pending_payment' && !isClosed(r))
}

function activeRows() {
  return tab.value === 'buyer' ? buyOrders.value : sellOrders.value
}

function clearExpireTimer() {
  if (expireTimer) { clearTimeout(expireTimer); expireTimer = null }
}

function stopOrderTimers() {
  if (secondTimer) { clearInterval(secondTimer); secondTimer = null }
  if (pollTimer) { clearInterval(pollTimer); pollTimer = null }
  clearExpireTimer()
}

async function refreshActiveOrders() {
  const role = tab.value
  if (role !== 'buyer' && role !== 'seller') return
  try {
    await loadOrders(role, true)
    await refreshMe()
  } catch (e) {
    ElMessage.error(e.message)
  }
  ensureOrderTimers()
}

function ensureOrderTimers() {
  const active = tab.value === 'buyer' || tab.value === 'seller'
  if (!active || !hasPendingPayment(activeRows())) { stopOrderTimers(); return }

  // 每秒刷新本地时钟，仅用于驱动倒计时显示
  if (!secondTimer) {
    secondTimer = setInterval(() => { now.value = Date.now() }, 1000)
  }

  // 取最近一笔待支付订单的到期时刻，到期后约 1200ms 再强制刷新（留足后端 expireOverdue 惰性过期余量）
  clearExpireTimer()
  const pending = activeRows().filter((r) => r.status === 'pending_payment' && !isClosed(r) && r.payment_expires_at)
  if (pending.length) {
    const nearest = Math.min(...pending.map((r) => r.payment_expires_at))
    const delay = Math.max(1200, nearest - Date.now() + 1200)
    expireTimer = setTimeout(() => {
      expireTimer = null
      refreshActiveOrders()
    }, delay)
  }

  // 15 秒兜底轮询：避免一次性刷新遗漏
  if (!pollTimer) {
    pollTimer = setInterval(() => {
      if (!hasPendingPayment(activeRows())) { stopOrderTimers(); return }
      refreshActiveOrders()
    }, 15000)
  }
}

function goPay(row) {
  if (!row.payment_qr_token) {
    ElMessage.warning('支付链接已失效，请重新下单')
    return
  }
  router.push(`/pay/${row.payment_qr_token}`)
}

const avatarSrc = computed(() => user.value?.avatar || defaultAvatar)

function onAvatarError(e) {
  e.target.src = defaultAvatar
}

// 兼容后端字段：cond/condition、cover 兜底
function normalize(p) {
  return { ...p, cond: p.cond || p.condition || '', cover: p.cover || '' }
}

async function loadListed(force = false) {
  if (loaded.listed && !force) return
  loading.listed = true
  try {
    const list = (await http.get('/products', { params: { seller: 'me', status: 'all', pageSize: 50 } })).list || []
    listed.value = list.map(normalize)
    loaded.listed = true
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.listed = false
  }
}
async function loadOrders(role, force = false) {
  if (loaded[role] && !force) return
  loading[role] = true
  try {
    const list = (await http.get('/orders', { params: { role } })).list || []
    if (role === 'buyer') buyOrders.value = list
    else sellOrders.value = list
    loaded[role] = true
    ensureOrderTimers()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading[role] = false
  }
}
async function loadFavs(force = false) {
  if (loaded.fav && !force) return
  loading.fav = true
  try {
    const list = (await http.get('/favorites')).list || []
    favs.value = list.map(normalize)
    loaded.fav = true
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.fav = false
  }
}

async function refreshMe() {
  await userStore.fetchMe()
  user.value = userStore.user
  if (userStore.stats) stats.value = userStore.stats
}

function onTab(name) {
  if (name === 'listed') loadListed()
  else if (name === 'buyer') loadOrders('buyer')
  else if (name === 'seller') loadOrders('seller')
  else if (name === 'fav') loadFavs()
  ensureOrderTimers()
}

async function setStatus(row, status) {
  try {
    await http.patch(`/products/${row.id}/status`, { status })
    ElMessage.success(status === 'sold' ? '已标记为售出' : '已重新上架')
    await refreshMe()
    loadListed(true)
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function removeProduct(row) {
  try {
    await ElMessageBox.confirm(`确定删除「${row.title}」吗？删除后不可恢复。`, '删除商品', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' })
  } catch {
    return
  }
  try {
    await http.delete(`/products/${row.id}`)
    ElMessage.success('已删除')
    await refreshMe()
    loadListed(true)
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function orderAction(row, action) {
  const label = action === 'complete' ? '确认收货' : '取消订单'
  try {
    await ElMessageBox.confirm(action === 'complete' ? '确认已经拿到宝贝并完成交易？' : '确定取消这笔订单吗？商品会重新上架。', label, { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.patch(`/orders/${row.id}`, { action })
    ElMessage.success(action === 'complete' ? '交易完成 🎉' : '订单已取消')
    // 订单状态变化会同时影响「我买到的」「我卖出的」和「我的发布」三份数据，统一强制刷新
    await refreshMe()
    await Promise.all([loadOrders('buyer', true), loadOrders('seller', true), loadListed(true)])
    ensureOrderTimers()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

/* ---------- 编辑资料 ---------- */
const editVisible = ref(false)
const editSaving = ref(false)
const editRef = ref(null)
const editForm = reactive({ nickname: '', campus: '', bio: '' })
const editRules = {
  nickname: [
    { required: true, message: '请输入昵称', trigger: 'blur' },
    { max: 24, message: '昵称不能超过 24 个字', trigger: 'blur' }
  ],
  campus: [{ required: true, message: '请选择校区', trigger: 'change' }],
  bio: [{ max: 120, message: '简介不能超过 120 个字', trigger: 'blur' }]
}

function openEdit() {
  editForm.nickname = user.value?.nickname || ''
  editForm.campus = user.value?.campus || ''
  editForm.bio = user.value?.bio || ''
  editVisible.value = true
  editRef.value?.clearValidate()
}

async function saveProfile() {
  if (editSaving.value) return
  try {
    await editRef.value.validate()
  } catch {
    return
  }
  editSaving.value = true
  try {
    const d = await http.put('/auth/me', {
      nickname: editForm.nickname.trim(),
      campus: editForm.campus,
      bio: editForm.bio.trim(),
      avatar: user.value?.avatar || ''
    })
    userStore.user = d.user
    localStorage.setItem('sg_user', JSON.stringify(d.user))
    user.value = d.user
    ElMessage.success('资料已更新')
    editVisible.value = false
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    editSaving.value = false
  }
}

onMounted(async () => {
  try {
    await refreshMe()
    await Promise.all([loadListed(true), loadOrders('buyer', true), loadOrders('seller', true), loadFavs(true)])
  } finally {
    booting.value = false
    ensureOrderTimers()
  }
})

onBeforeUnmount(() => {
  stopOrderTimers()
})
</script>

<style scoped>
.profile-head { display: flex; align-items: center; gap: 18px; padding: 22px 26px; margin-bottom: 18px; flex-wrap: wrap; }
.avatar { width: 72px; height: 72px; border-radius: 50%; }
.who { flex: 1; min-width: 220px; }
.who h2 { margin: 0 0 6px; font-size: 22px; }
.who h2 .muted { font-size: 13px; font-weight: 400; }
.who p { margin: 0; color: var(--sg-muted); font-size: 13px; display: flex; align-items: center; gap: 4px; }
.dot-sep { margin: 0 4px; }
.chips { display: flex; gap: 10px; }
.chip { background: var(--sg-green-light); border-radius: 12px; padding: 10px 16px; display: flex; flex-direction: column; align-items: center; min-width: 62px; }
.chip b { font-size: 20px; color: var(--sg-green-dark); }
.chip span { font-size: 12px; color: var(--sg-muted); }
.edit-btn { margin-left: auto; }

.tabs-card { padding: 8px 18px 20px; }
.table-scroll { overflow-x: auto; }
.p-cell { display: flex; align-items: center; gap: 12px; cursor: pointer; }
.p-cover { width: 62px; height: 46px; border-radius: 8px; object-fit: cover; background: #eef2ee; }
.p-title { font-size: 14px; }
.countdown { margin-top: 4px; font-size: 12px; color: #b07a10; display: flex; align-items: center; gap: 4px; }
.countdown.expired { color: #e06a5a; }
.countdown .muted { color: var(--sg-muted); }
.small { font-size: 12px; }
.grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 18px; }
@media (max-width: 960px) { .grid { grid-template-columns: repeat(2, 1fr); } }
</style>
