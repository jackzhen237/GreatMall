<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { getProductList, getCategoryTree, getBrandList } from '@/api/product'
import { storeListAll } from '@/api/fulfillment'
import ProductCard from '@/components/ProductCard.vue'

const router = useRouter()
const products = ref<any[]>([])
const categories = ref<any[]>([])
const brands = ref<any[]>([])
const stores = ref<any[]>([])
const keyword = ref('')

onMounted(async () => {
  try { const r: any = await getProductList({ pageNum: 1, pageSize: 8 }); products.value = r?.list || r || [] } catch { }
  try { const r: any = await getCategoryTree(); categories.value = r || [] } catch { }
  try { const r: any = await getBrandList(); brands.value = r || [] } catch { }
  try { const r: any = await storeListAll(); stores.value = r || [] } catch { }
})

function onSearch() {
  if (keyword.value) router.push(`/products?keyword=${encodeURIComponent(keyword.value)}`)
}
</script>

<template>
  <div class="home">
    <section class="hero">
      <h1>即时零售 · 30分钟极速送达</h1>
      <div class="search-bar">
        <input v-model="keyword" @keyup.enter="onSearch" placeholder="搜索商品..." />
        <button @click="onSearch">搜索</button>
      </div>
    </section>

    <section class="section" v-if="categories.length">
      <h2 class="section-title">商品分类</h2>
      <div class="category-grid">
        <div v-for="cat in categories.slice(0, 8)" :key="cat.id" class="category-card" @click="router.push(`/products?categoryId=${cat.id}`)">
          <div class="cat-icon">📦</div>
          <div class="cat-name">{{ cat.name }}</div>
        </div>
      </div>
    </section>

    <section class="section" v-if="products.length">
      <h2 class="section-title">热销商品</h2>
      <div class="product-grid">
        <ProductCard v-for="p in products" :key="p.id" :product="p" />
      </div>
    </section>

    <section class="section" v-if="stores.length">
      <h2 class="section-title">附近门店</h2>
      <div class="store-grid">
        <div v-for="s in stores.slice(0, 6)" :key="s.id || s.storeId" class="store-card">
          <div class="store-name">{{ s.name || s.storeName }}</div>
          <div class="store-info">{{ s.address || s.distanceText || '' }}</div>
        </div>
      </div>
    </section>

    <section class="section" v-if="brands.length">
      <h2 class="section-title">品牌推荐</h2>
      <div class="brand-grid">
        <div v-for="b in brands.slice(0, 8)" :key="b.id" class="brand-card">
          <div class="brand-name">{{ b.name }}</div>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.hero { text-align: center; padding: 3rem 1rem; background: linear-gradient(135deg, #FF6B00, #FF8C33); color: #fff; }
.hero h1 { font-size: 2rem; font-weight: 700; margin-bottom: 1.5rem; }
.search-bar { display: flex; max-width: 500px; margin: 0 auto; }
.search-bar input { flex: 1; padding: 0.75rem 1rem; border: none; border-radius: 8px 0 0 8px; font-size: 1rem; outline: none; }
.search-bar button { padding: 0.75rem 1.5rem; background: #333; color: #fff; border: none; border-radius: 0 8px 8px 0; cursor: pointer; font-size: 1rem; }
.section { max-width: 1200px; margin: 2rem auto; padding: 0 1.5rem; }
.section-title { font-size: 1.375rem; font-weight: 700; margin-bottom: 1rem; }
.category-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 1rem; }
.category-card { text-align: center; padding: 1.5rem 0.5rem; background: #f8f8f8; border-radius: 10px; cursor: pointer; transition: transform 0.2s; }
.category-card:hover { transform: translateY(-2px); }
.cat-icon { font-size: 2rem; margin-bottom: 0.5rem; }
.cat-name { font-size: 0.9375rem; font-weight: 500; }
.product-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 1rem; }
.store-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 1rem; }
.store-card { padding: 1rem; background: #fff; border: 1px solid #eee; border-radius: 8px; }
.store-name { font-weight: 600; margin-bottom: 0.25rem; }
.store-info { font-size: 0.8125rem; color: #888; }
.brand-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 1rem; }
.brand-card { padding: 1.5rem 1rem; background: #f8f8f8; border-radius: 10px; text-align: center; }
.brand-name { font-weight: 600; }
@media (max-width: 768px) { .product-grid, .category-grid, .brand-grid { grid-template-columns: repeat(2, 1fr); } .store-grid { grid-template-columns: 1fr; } }
</style>
