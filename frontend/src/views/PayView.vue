<template>
  <div class="page pay-page">
    <div v-if="loading" class="panel pay-card">
      <el-skeleton :rows="6" animated />
    </div>

    <el-empty v-else-if="loadError" :description="loadError">
      <el-button type="primary" round @click="router.push('/market')">去逛逛市场</el-button>
    </el-empty>

    <div v-else class="panel pay-card">
      <div v-if="product" class="pay-product">
        <img :src="product.cover || emptyImg" class="pay-cover" alt="商品封面" @error="onImgError" />
        <div class="pay-product-info">
          <b>{{ product.title }}</b>
          <span class="muted small">卖家：{{ seller?.nickname || '拾光卖家' }}</span>
        </div>
        <div class="pay-price">¥{{ formatPrice(product.price) }}</div>
      </div>

      <PaymentDialog
        :payment="payment"
        :token="token"
        @go-profile="goProfile"
        @browse="goBrowse"
        @close="goBrowse"
      />
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import http from '../api/http'
import PaymentDialog from '../components/PaymentDialog.vue'
import emptyImg from '../assets/empty.svg'

const route = useRoute()
const router = useRouter()

const token = route.params.token || ''
const payment = ref(null)
const product = ref(null)
const seller = ref(null)
const loading = ref(true)
const loadError = ref('')

function formatPrice(v) {
  const n = Number(v || 0)
  return Number.isInteger(n) ? n : n.toFixed(2)
}

function onImgError(e) {
  const el = e.target
  if (el.src !== emptyImg) el.src = emptyImg
}

async function load() {
  if (!token) {
    loadError.value = '支付链接无效'
    loading.value = false
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    const d = await http.get(`/payments/${token}`)
    payment.value = d.payment
    product.value = d.product
    seller.value = d.seller
  } catch (e) {
    loadError.value = e.message
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

function goProfile() {
  router.push({ path: '/me', query: { tab: 'buyer' } })
}

function goBrowse() {
  router.push('/market')
}

onMounted(load)
</script>

<style scoped>
.pay-page {
  display: flex;
  justify-content: center;
}
.pay-card {
  width: 100%;
  max-width: 460px;
  padding: 22px;
}

.pay-product {
  display: flex;
  align-items: center;
  gap: 12px;
  padding-bottom: 16px;
  margin-bottom: 16px;
  border-bottom: 1px dashed var(--sg-line);
}
.pay-cover {
  width: 64px;
  height: 64px;
  border-radius: 12px;
  object-fit: cover;
  flex: none;
  background: #eef2ee;
}
.pay-product-info {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.pay-product-info b {
  font-size: 15px;
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.pay-price {
  color: #d9482b;
  font-weight: 700;
  font-size: 18px;
  flex: none;
}
</style>
