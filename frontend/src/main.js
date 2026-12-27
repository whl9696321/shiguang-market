import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/dist/locale/zh-cn.mjs'
import {
  Monitor,
  Reading,
  Basketball,
  ShoppingBag,
  House,
  Headset,
  MagicStick,
  MoreFilled,
  User,
  Goods,
  Tickets,
  Wallet,
  TrendCharts,
  PriceTag,
  Plus,
  DataAnalysis,
  ArrowDown,
  SwitchButton,
  View,
  Star,
  StarFilled,
  Location,
  Clock,
  Cpu,
  Search,
  InfoFilled
} from '@element-plus/icons-vue'
import App from './App.vue'
import router from './router'
import './assets/main.css'

const app = createApp(App)
app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })

// 按需全局注册当前视图用到的图标（含后端分类动态返回的图标名）
const globalIcons = {
  Monitor,
  Reading,
  Basketball,
  ShoppingBag,
  House,
  Headset,
  MagicStick,
  MoreFilled,
  User,
  Goods,
  Tickets,
  Wallet,
  TrendCharts,
  PriceTag,
  Plus,
  DataAnalysis,
  ArrowDown,
  SwitchButton,
  View,
  Star,
  StarFilled,
  Location,
  Clock,
  Cpu,
  Search,
  InfoFilled
}
for (const [name, comp] of Object.entries(globalIcons)) app.component(name, comp)

app.mount('#app')
