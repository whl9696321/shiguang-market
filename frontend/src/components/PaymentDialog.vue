<template>
  <div class="pay-panel">
    <!-- 加载中 -->
    <div v-if="panelLoading" class="pay-loading">
      <el-skeleton :rows="5" animated />
    </div>

    <!-- 支付记录不存在 -->
    <div v-else-if="!paymentData" class="pay-result">
      <el-empty description="支付记录不存在或已失效" />
    </div>

    <template v-else>
      <!-- 待支付：二维码 + 倒计时 + 模拟支付 -->
      <div v-if="status === 'pending'" class="pay-body">
        <div class="pay-head">
          <div class="pay-provider">
            <span class="pm-badge" :class="paymentData.provider">{{ providerLabel }}</span>
          </div>
          <div class="pay-amount">¥{{ formatPrice(amount) }}</div>
        </div>

        <div class="qr-box">
          <img
            v-if="paymentData.qr_data_url"
            :src="paymentData.qr_data_url"
            alt="支付二维码"
            class="qr-img"
            @error="onQrError"
          />
          <div v-else class="qr-fallback">二维码生成中…</div>
          <div class="countdown" :class="{ warn: remaining <= 60 }">
            <el-icon><Clock /></el-icon>
            <span>支付剩余时间 {{ countdownText }}</span>
          </div>
        </div>

        <div class="pay-notice">演示环境 · 模拟支付，不会产生真实扣款</div>

        <div class="pay-actions">
          <el-button
            type="primary"
            round
            class="action-btn"
            :loading="mockPayLoading"
            :disabled="!token"
            @click="mockPay"
          >
            模拟扫码支付
          </el-button>
          <el-button round class="action-btn" :loading="refreshing" @click="refresh">
            我已完成支付，刷新状态
          </el-button>
        </div>
      </div>

      <!-- 支付成功 -->
      <div v-else-if="status === 'paid'" class="pay-result">
        <el-icon class="result-icon success"><CircleCheck /></el-icon>
        <h3>支付成功</h3>
        <p class="muted result-desc">订单待确认收货，可在个人中心查看订单进度</p>
        <div class="pay-actions">
          <el-button type="primary" round class="action-btn" @click="emit('go-profile')">
            去个人中心
          </el-button>
          <el-button round class="action-btn" @click="emit('browse')">再逛逛</el-button>
        </div>
      </div>

      <!-- 已过期 / 已关闭 -->
      <div v-else class="pay-result">
        <el-icon class="result-icon danger"><CircleClose /></el-icon>
        <h3>{{ status === 'closed' ? '订单已取消' : '支付已过期' }}</h3>
        <p class="muted result-desc">
          {{ status === 'closed' ? '支付已关闭，商品已重新上架' : '支付已过期，订单已自动取消，商品已重新上架' }}
        </p>
        <div class="pay-actions">
          <el-button round class="action-btn" @click="emit('close')">关闭</el-button>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup>
import { computed, ref, watch, onMounted, onUnmounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Clock, CircleCheck, CircleClose } from '@element-plus/icons-vue'
import http from '../api/http'

const props = defineProps({
  // 下单后后端返回的 payment 对象；也可只传 token 由组件自行加载
  payment: { type: Object, default: null },
  token: { type: String, default: '' }
})

const emit = defineEmits(['close', 'paid', 'expired', 'go-profile', 'browse'])

const paymentData = ref(props.payment ? { ...props.payment } : null)
const panelLoading = ref(!props.payment && !!props.token)
const mockPayLoading = ref(false)
const refreshing = ref(false)
const remaining = ref(0)
let timer = null
let pollTimer = null
let notifiedFinal = false

const token = computed(() => props.token || paymentData.value?.qr_token || '')
const status = computed(() => paymentData.value?.status || '')
const amount = computed(() => paymentData.value?.amount ?? 0)
const providerLabel = computed(
  () =>
    paymentData.value?.provider_name ||
    (paymentData.value?.provider === 'alipay' ? '支付宝' : '微信支付')
)

const countdownText = computed(() => {
  const m = Math.floor(remaining.value / 60)
  const s = remaining.value % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
})

function formatPrice(v) {
  const n = Number(v || 0)
  return Number.isInteger(n) ? n : n.toFixed(2)
}

function onQrError(e) {
  e.target.style.visibility = 'hidden'
}

function applyPayment(p) {
  if (!p) return
  paymentData.value = p
  if (p.expires_at) {
    remaining.value = Math.max(0, Math.ceil((p.expires_at - Date.now()) / 1000))
  }
  if (p.status === 'paid') {
    if (!notifiedFinal) {
      emit('paid')
      notifiedFinal = true
    }
  } else if (p.status === 'expired' || p.status === 'closed') {
    if (!notifiedFinal) {
      emit('expired')
      notifiedFinal = true
    }
  } else {
    notifiedFinal = false
  }
}

watch(
  () => props.payment,
  (p) => {
    if (p) applyPayment(p)
  },
  { deep: true }
)

async function loadPayment() {
  if (!token.value) return
  panelLoading.value = true
  try {
    const d = await http.get(`/payments/${token.value}`)
    applyPayment(d.payment)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    panelLoading.value = false
  }
}

function tick() {
  if (!paymentData.value || status.value !== 'pending') return
  if (paymentData.value.expires_at) {
    remaining.value = Math.max(0, Math.ceil((paymentData.value.expires_at - Date.now()) / 1000))
  }
  if (remaining.value <= 0) handleExpired()
}

function handleExpired() {
  if (status.value !== 'pending') return
  paymentData.value = { ...paymentData.value, status: 'expired' }
  if (!notifiedFinal) {
    emit('expired')
    notifiedFinal = true
  }
  ElMessage.warning('支付二维码已过期')
}

async function mockPay() {
  if (!token.value || mockPayLoading.value) return
  mockPayLoading.value = true
  try {
    const d = await http.post(`/payments/${token.value}/mock-pay`)
    applyPayment(d.payment)
    ElMessage.success(d.alreadyPaid ? '该订单已经支付过啦' : '模拟支付成功')
  } catch (e) {
    ElMessage.error(e.message)
    // 409（过期/已关闭）等情况以服务端状态为准，刷新一次
    await refresh()
  } finally {
    mockPayLoading.value = false
  }
}

async function refresh() {
  if (!token.value) return
  refreshing.value = true
  try {
    const d = await http.get(`/payments/${token.value}`)
    applyPayment(d.payment)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    refreshing.value = false
  }
}

onMounted(() => {
  if (paymentData.value?.expires_at) {
    remaining.value = Math.max(0, Math.ceil((paymentData.value.expires_at - Date.now()) / 1000))
  }
  if (!paymentData.value && token.value) loadPayment()
  timer = setInterval(tick, 1000)
  // 待支付期间每 5 秒轮询一次，及时同步后端状态
  pollTimer = setInterval(() => {
    if (status.value === 'pending') refresh()
  }, 5000)
})

onUnmounted(() => {
  if (timer) clearInterval(timer)
  if (pollTimer) clearInterval(pollTimer)
})
</script>

<style scoped>
.pay-panel { width: 100%; }
.pay-loading { padding: 12px 4px; }

.pay-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}
.pay-provider { display: flex; align-items: center; }
.pm-badge {
  padding: 4px 12px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 600;
}
.pm-badge.wechat { background: var(--sg-green-light); color: var(--sg-green-dark); }
.pm-badge.alipay { background: #e8f1fc; color: #1d5f9e; }
.pay-amount { color: #d9482b; font-weight: 700; font-size: 26px; }

.qr-box {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  background: #f6f9f7;
  border-radius: 14px;
  padding: 18px;
}
.qr-img { width: 210px; height: 210px; object-fit: contain; border-radius: 8px; }
.qr-fallback {
  width: 210px;
  height: 210px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--sg-muted);
  font-size: 13px;
}
.countdown {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  color: var(--sg-green-dark);
  font-weight: 600;
}
.countdown.warn { color: #d9482b; }

.pay-notice {
  margin: 14px 0 0;
  text-align: center;
  font-size: 12px;
  color: var(--sg-muted);
  background: #fff8ec;
  border: 1px dashed var(--sg-amber);
  border-radius: 10px;
  padding: 8px 12px;
}

.pay-actions {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 16px;
}
.action-btn { width: 100%; }

.pay-result {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 18px 8px 6px;
  text-align: center;
}
.result-icon { font-size: 52px; margin-bottom: 10px; }
.result-icon.success { color: var(--sg-green); }
.result-icon.danger { color: #d9482b; }
.pay-result h3 { margin: 0 0 8px; font-size: 18px; }
.result-desc { margin: 0 0 18px; font-size: 13px; line-height: 1.7; }
</style>
