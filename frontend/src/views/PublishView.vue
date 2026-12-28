<template>
  <div class="page publish">
    <div class="section-head" style="margin-top: 4px">
      <h2>发布闲置 <span class="sub">拍得清楚一点，卖得更快一点</span></h2>
    </div>

    <div class="layout">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" class="panel form-card" size="large">
        <el-form-item label="商品标题" prop="title">
          <el-input v-model="form.title" maxlength="40" show-word-limit placeholder="例：iPad 9 64G 9成新 带保护壳" />
        </el-form-item>

        <div class="two-col">
          <el-form-item label="分类" prop="category_id">
            <el-select v-model="form.category_id" placeholder="选择分类" style="width: 100%">
              <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="成色" prop="condition">
            <el-select v-model="form.condition" style="width: 100%">
              <el-option v-for="c in ['全新', '九五成新', '九成新', '八成新', '七成新']" :key="c" :label="c" :value="c" />
            </el-select>
          </el-form-item>
        </div>

        <div class="two-col">
          <el-form-item label="出售价（元）" prop="price">
            <el-input-number v-model="form.price" :min="1" :max="99999" :precision="2" :step="5" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="原价（选填）">
            <el-input-number v-model="form.original_price" :min="0" :max="99999" :precision="2" :step="10" controls-position="right" style="width: 100%" />
          </el-form-item>
        </div>

        <el-form-item label="交易地点" prop="location">
          <el-input v-model="form.location" maxlength="20" placeholder="例：东校区·图书馆门口" />
        </el-form-item>

        <el-form-item label="宝贝描述" prop="description">
          <el-input v-model="form.description" type="textarea" :rows="5" maxlength="800" show-word-limit placeholder="讲讲成色、入手渠道、配件、为什么出……" />
        </el-form-item>

        <el-form-item label="商品图片（1-6 张，第一张作为封面）" prop="images">
          <el-upload
            v-model:file-list="fileList"
            list-type="picture-card"
            :auto-upload="false"
            :limit="6"
            multiple
            accept="image/*"
            :disabled="submitting"
            :on-exceed="onExceed"
            :on-change="onChange"
            :on-remove="onRemove"
          >
            <el-icon><Plus /></el-icon>
          </el-upload>
          <div class="upload-tip">
            <el-icon><InfoFilled /></el-icon>
            上传后 后端 会用 Python 图像服务自动提取封面主色调，展示在商品详情页
          </div>
        </el-form-item>

        <div class="submit-row">
          <el-button type="primary" size="large" round :loading="submitting" loading-text="发布中…" :disabled="submitting" @click="submit">发布宝贝</el-button>
          <el-button size="large" round :disabled="submitting" @click="reset">重置</el-button>
        </div>
        <div v-if="submitting" class="upload-tip">
          <el-icon><InfoFilled /></el-icon>
          正在上传图片并发布，请稍候，不要重复点击…
        </div>
      </el-form>

      <aside class="tips panel">
        <h3>📌 发布小贴士</h3>
        <ul>
          <li>标题写清 <b>品牌 + 型号 + 成色</b>，更容易被搜到</li>
          <li>第一张图放最清楚的正面照，作为封面</li>
          <li>如实描述瑕疵，同校面交更放心</li>
          <li>发布后可在「个人中心 → 我的发布」里改状态或删除</li>
          <li>价格会由 <b>x86-64 汇编</b> 程序生成一个 SG 校验码，用来核对价格没被改过</li>
        </ul>
      </aside>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElNotification } from 'element-plus'
import http from '../api/http'

const router = useRouter()
const formRef = ref(null)
const categories = ref([])
const fileList = ref([])
const submitting = ref(false)
const MAX_IMG_SIZE = 5 * 1024 * 1024

const form = reactive({
  title: '',
  category_id: null,
  price: 10,
  original_price: 0,
  condition: '九成新',
  location: '',
  description: ''
})

const rules = {
  title: [
    { required: true, message: '请填写标题', trigger: 'blur' },
    { min: 2, max: 40, message: '标题 2-40 个字', trigger: 'blur' }
  ],
  category_id: [{ required: true, message: '请选择分类', trigger: 'change' }],
  price: [{ required: true, message: '请填写价格', trigger: 'change' }],
  location: [{ required: true, message: '请填写交易地点', trigger: 'blur' }],
  description: [{ required: true, message: '请写几句描述', trigger: 'blur' }],
  images: [{ validator: validateImages, trigger: 'change' }]
}

// 图片不在 form 里单独存值，直接用 el-upload 的 fileList 校验，避免选了图仍报“至少上传一张图片”
function validateImages(rule, value, callback) {
  if (fileList.value.length) callback()
  else callback(new Error('至少上传一张图片'))
}

function revalidateImages() {
  try {
    const r = formRef.value?.validateField('images')
    if (r && typeof r.catch === 'function') r.catch(() => {})
  } catch (e) {
    /* 忽略校验失败 */
  }
}

onMounted(async () => {
  try {
    categories.value = (await http.get('/categories')).list
  } catch (e) {
    ElMessage.error(e.message)
  }
})

function onExceed() {
  ElMessage.warning('最多上传 6 张图片')
}
function onChange(file, list) {
  const raw = file.raw
  const name = file.name || '未命名文件'
  if (!raw) return
  if (!raw.type || !raw.type.startsWith('image/')) {
    fileList.value = list.filter((f) => f.uid !== file.uid)
    ElMessage.error(`「${name}」不是图片文件，只能上传图片`)
    revalidateImages()
    return
  }
  if (raw.size > MAX_IMG_SIZE) {
    fileList.value = list.filter((f) => f.uid !== file.uid)
    ElMessage.error(`「${name}」大小 ${(raw.size / 1024 / 1024).toFixed(1)}MB，单张图片不能超过 5MB`)
    revalidateImages()
    return
  }
  revalidateImages()
}

function onRemove(file, list) {
  fileList.value = list
  revalidateImages()
}

function reset() {
  formRef.value?.clearValidate()
  formRef.value?.resetFields()
  fileList.value = []
}

async function submit() {
  if (submitting.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  if (!fileList.value.length) {
    ElMessage.warning('至少上传一张商品图片')
    return
  }
  const tooBig = fileList.value.find((f) => f.raw && f.raw.size > MAX_IMG_SIZE)
  if (tooBig) {
    ElMessage.error(`「${tooBig.name}」超过 5MB，请更换后再提交`)
    return
  }
  const fd = new FormData()
  fd.append('title', form.title)
  fd.append('category_id', form.category_id)
  fd.append('price', form.price)
  fd.append('original_price', form.original_price || 0)
  fd.append('condition', form.condition)
  fd.append('location', form.location)
  fd.append('description', form.description)
  fileList.value.forEach((f) => {
    if (f.raw) fd.append('images', f.raw, f.name)
  })

  submitting.value = true
  try {
    const d = await http.post('/products', fd, { timeout: 60000 })
    ElNotification({
      title: '发布成功 🎉',
      type: 'success',
      duration: 3500,
      message: d.theme_color ? `Python 图像服务已提取封面主色调 ${d.theme_color}，马上跳转详情页` : '马上跳转详情页'
    })
    router.push(`/product/${d.id}`)
  } catch (e) {
    // 失败保留表单内容与已选图片，便于修改后重新提交
    ElMessage.error(e.message)
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.layout { display: grid; grid-template-columns: 1fr 300px; gap: 20px; align-items: start; }
.form-card { padding: 24px 26px 20px; }
.two-col { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
.upload-tip { font-size: 12px; color: var(--sg-muted); display: flex; align-items: center; gap: 5px; margin-top: 4px; }
.submit-row { display: flex; gap: 10px; margin-top: 6px; }
.tips { padding: 20px; }
.tips h3 { margin: 0 0 12px; font-size: 16px; }
.tips ul { margin: 0; padding-left: 18px; color: #4c5c54; font-size: 13px; line-height: 2; }
.tips b { color: var(--sg-green-dark); }
@media (max-width: 960px) { .layout { grid-template-columns: 1fr; } }
</style>