<template>
  <footer class="footer">
    <div class="footer-inner">
      <div class="row1">
        <img :src="logo" class="flogo" alt="logo" />
        <span>拾光集市 · 让每一件闲置都被看见</span>
      </div>
      <div class="row2">
        技术栈：Vue 3 + Vite + Element Plus + ECharts ｜ Java 主后端（HttpServer + sqlite-jdbc） ｜ Python（Pillow）推荐与图像服务 ｜ Java 统计服务 ｜ x86-64 汇编校验码 ｜ 微信 / 支付宝模拟扫码支付 ｜ SQLite
      </div>
      <div class="row3">课程设计演示项目 · 2026</div>
    </div>
  </footer>
</template>

<script setup>
import logo from '../assets/logo.svg'
</script>

<style scoped>
.footer { border-top: 1px solid var(--sg-line); background: #fff; margin-top: 20px; }
.footer-inner { max-width: 1200px; margin: 0 auto; padding: 22px 20px; color: var(--sg-muted); font-size: 12px; text-align: center; }
.row1 { display: flex; align-items: center; justify-content: center; gap: 8px; color: var(--sg-green-dark); font-weight: 600; font-size: 14px; }
.flogo { width: 22px; height: 22px; }
.row2 { margin-top: 8px; line-height: 1.7; }
.row3 { margin-top: 6px; opacity: .7; }
</style>