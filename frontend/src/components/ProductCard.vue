<template>
  <router-link :to="`/product/${item.id}`" class="card">
    <div class="cover-wrap">
      <img
        :src="`${item.cover || fallback}`"
        :alt="item.title"
        class="cover"
        loading="lazy"
        decoding="async"
        width="400"
        height="300"
      />
      <span v-if="item.status === 'reserved'" class="badge reserved">已预订</span>
      <span v-else-if="item.status === 'sold'" class="badge sold">已售出</span>
      <span class="cond">{{ item.cond }}</span>
    </div>
    <div class="body">
      <span v-if="showReason && item.reason" class="reason">{{ item.reason }}</span>
      <div class="title ellipsis-2">{{ item.title }}</div>
      <div class="price-row">
        <span class="price"><small>¥</small>{{ formatPrice(item.price) }}</span>
        <span v-if="item.original_price" class="price-origin">¥{{ formatPrice(item.original_price) }}</span>
      </div>
      <div class="meta">
        <span class="cat"><i :style="{ background: item.theme_color || '#2f7d5b' }"></i>{{ item.category_name }}</span>
        <span class="views"><el-icon aria-hidden="true"><View /></el-icon>{{ item.views }}</span>
      </div>
      <div class="seller">
        <span class="dot">{{ (item.seller_nickname || '拾').slice(0, 1) }}</span>
        <span class="ellipsis-1">{{ item.seller_nickname }}</span>
        <span class="loc ellipsis-1">{{ item.location }}</span>
      </div>
    </div>
  </router-link>
</template>

<script setup>
import fallback from '../assets/empty.svg'

defineProps({ item: { type: Object, required: true }, showReason: { type: Boolean, default: false } })

function formatPrice(v) {
  const n = Number(v || 0)
  return Number.isInteger(n) ? n : n.toFixed(2)
}
</script>

<style scoped>
.card { background: #fff; border-radius: 16px; overflow: hidden; border: 1px solid var(--sg-line); display: flex; flex-direction: column; transition: transform .18s, box-shadow .18s; }
.card:hover { transform: translateY(-3px); box-shadow: 0 12px 26px rgba(31, 93, 67, .12); }
.card:focus-visible { outline: 2px solid var(--sg-green); outline-offset: 2px; }
.cover-wrap { position: relative; aspect-ratio: 4 / 3; background: #eef2ee; overflow: hidden; }
.cover { width: 100%; height: 100%; object-fit: cover; transition: transform .3s; }
.card:hover .cover { transform: scale(1.04); }
.badge { position: absolute; top: 10px; left: 10px; padding: 2px 10px; border-radius: 999px; color: #fff; font-size: 12px; }
.badge.reserved { background: #e8a33d; }
.badge.sold { background: #7b8a82; }
.cond { position: absolute; top: 10px; right: 10px; padding: 2px 9px; border-radius: 999px; background: rgba(0, 0, 0, .55); color: #fff; font-size: 11px; }
.body { padding: 12px 14px 13px; display: flex; flex-direction: column; gap: 8px; flex: 1; }
.reason { align-self: flex-start; font-size: 11px; color: #2b5f9e; background: #eaf2fd; padding: 2px 8px; border-radius: 999px; }
.title { font-size: 14px; line-height: 1.45; min-height: 40px; }
.price-row { display: flex; align-items: baseline; }
.price { font-size: 20px; }
.meta { display: flex; justify-content: space-between; align-items: center; font-size: 12px; color: var(--sg-muted); }
.cat { display: inline-flex; align-items: center; gap: 5px; }
.cat i { width: 8px; height: 8px; border-radius: 2px; display: inline-block; }
.views { display: inline-flex; align-items: center; gap: 3px; }
.seller { display: flex; align-items: center; gap: 6px; font-size: 12px; color: #57655e; border-top: 1px dashed var(--sg-line); padding-top: 9px; }
.dot { width: 20px; height: 20px; border-radius: 50%; background: var(--sg-green-light); color: var(--sg-green-dark); display: inline-flex; align-items: center; justify-content: center; font-size: 11px; font-weight: 700; flex: none; }
.loc { margin-left: auto; color: var(--sg-muted); max-width: 96px; text-align: right; }
</style>
