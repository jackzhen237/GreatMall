<script setup lang="ts">
import { ref, watch, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getProductList, getCategoryTree, searchProducts } from '@/api/product'
import ProductCard from '@/components/ProductCard.vue'

const route = useRoute()
const router = useRouter()
const products = ref<any[]>([])
const categories = ref<any[]>([])
const keyword = ref((route.query.keyword as string) || '')
const sortBy = ref('')
const loading = ref(false)

let debounceTimer: any = null

onMounted(async () => {
  try { const r: any = await getCategoryTree(); categories.value = r || [] } catch { }
  fetchProducts()
})

function fetchProducts() {
  loading.value = true
  const kw = keyword.value.trim()
  const catId = route.query.categoryId
  const promise = kw ? searchProducts(kw) : getProductList({ productCategoryId: catId || undefined, pageNum: 1, pageSize: 50 })
  promise.then((res: any) => {
    products.value = res?.list || res || []
  }).catch(() => {}).finally(() => loading.value = false)
}

watch(keyword, () => {
  clearTimeout(debounceTimer)
  debounceTimer = setTimeout(fetchProducts, 300)
})

watch(sortBy, () => {
  const s = sortBy.value
  if (s === 'priceAsc') products.value.sort((a, b) => (a.price || 0) - (b.price || 0))
  else if (s === 'priceDesc') products.value.sort((a, b) => (b.price || 0) - (a.price || 0))
  else if (s === 'sales') products.value.sort((a, b) => (b.sale || 0) - (a.sale || 0))
})

function selectCategory(catId: number | null) {
  router.push(catId ? `/products?categoryId=${catId}` : '/products')
  setTimeout(fetchProducts, 50)
}
</script>

<template>
  <div class="product-list-page">
    <aside class="sidebar">
      <h3>商品分类</h3>
      <ul>
        <li @click="selectCategory(null)" :class="{ active: !route.query.categoryId }">全部分类</li>
        <li v-for="cat in categories" :key="cat.id" @click="selectCategory(cat.id)"
            :class="{ active: String(route.query.categoryId) === String(cat.id) }">{{ cat.name }}</li>
      </ul>
    </aside>
    <main class="main-area">
      <div class="toolbar">
        <input v-model="keyword" placeholder="搜索商品..." class="search-input" />
        <select v-model="sortBy">
          <option value="">默认排序</option>
          <option value="priceAsc">价格升序</option>
          <option value="priceDesc">价格降序</option>
          <option value="sales">销量优先</option>
        </select>
      </div>
      <div v-if="loading" class="status-box">加载中...</div>
      <div v-else-if="!products.length" class="status-box">暂无商品</div>
      <div v-else class="product-grid">
        <ProductCard v-for="p in products" :key="p.id" :product="p" />
      </div>
    </main>
  </div>
</template>

<style scoped>
.product-list-page { display: flex; max-width: 1200px; margin: 0 auto; padding: 1.5rem; gap: 1.5rem; }
.sidebar { width: 200px; flex-shrink: 0; background: #fff; border-radius: 8px; padding: 1rem; border: 1px solid #eee; }
.sidebar h3 { font-size: 1rem; margin-bottom: 0.75rem; }
.sidebar ul { list-style: none; padding: 0; }
.sidebar li { padding: 0.5rem 0.75rem; cursor: pointer; border-radius: 6px; font-size: 0.875rem; color: #555; }
.sidebar li:hover, .sidebar li.active { background: #FFF3E0; color: #FF6B00; font-weight: 600; }
.main-area { flex: 1; min-width: 0; }
.toolbar { display: flex; gap: 1rem; margin-bottom: 1rem; }
.search-input { padding: 0.5rem 0.75rem; border: 1px solid #ddd; border-radius: 6px; width: 250px; font-size: 0.9375rem; }
.toolbar select { padding: 0.5rem; border: 1px solid #ddd; border-radius: 6px; }
.product-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 1rem; }
.status-box { text-align: center; padding: 3rem; color: #999; }
@media (max-width: 768px) { .product-list-page { flex-direction: column; } .sidebar { width: 100%; } .product-grid { grid-template-columns: repeat(2, 1fr); } }
</style>
