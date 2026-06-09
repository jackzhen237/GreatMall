<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { getProductDetail } from '@/api/product'
import { useCartStore } from '@/stores/useCartStore'

const route = useRoute()
const cartStore = useCartStore()
const product = ref<any>(null)
const quantity = ref(1)
const loading = ref(true)

onMounted(async () => {
  try {
    const id = Number(route.params.id)
    const res: any = await getProductDetail(id)
    product.value = res
  } catch { } finally { loading.value = false }
})

function addToCart() {
  if (!product.value) return
  // 从产品 SKU 列表中获取第一个 SKU ID
  const skuList = product.value.skuStockList
  const skuId = skuList?.length ? skuList[0].id : undefined
  cartStore.addToCart({
    productId: product.value.id,
    productSkuId: skuId,
    productName: product.value.name || product.value.productName,
    productPic: product.value.pic || product.value.productPic,
    price: product.value.price || product.value.productPrice,
    quantity: quantity.value,
  })
}
</script>

<template>
  <div class="product-detail" v-if="!loading && product">
    <div class="detail-grid">
      <div class="detail-image">
        <img :src="product.pic || product.productPic || 'https://picsum.photos/500/500'" :alt="product.name" />
      </div>
      <div class="detail-info">
        <h1 class="product-name">{{ product.name || product.productName }}</h1>
        <p class="product-brand" v-if="product.brandName">品牌：{{ product.brandName }}</p>
        <div class="price-row">
          <span class="current-price">&yen;{{ product.price || product.productPrice }}</span>
          <span class="original-price" v-if="product.originalPrice">&yen;{{ product.originalPrice }}</span>
          <span class="sales" v-if="product.sale">已售 {{ product.sale }}</span>
        </div>
        <div class="specs" v-if="product.subTitle || product.description">
          <p>{{ product.subTitle || product.description }}</p>
        </div>
        <div class="quantity-row">
          <span>数量</span>
          <button @click="quantity = Math.max(1, quantity - 1)">-</button>
          <span class="qty">{{ quantity }}</span>
          <button @click="quantity++">+</button>
        </div>
        <div class="action-row">
          <button class="btn-cart" @click="addToCart">加入购物车</button>
          <button class="btn-buy" @click="addToCart(); $router.push('/cart')">立即购买</button>
        </div>
        <div class="stock-info" v-if="product.stock !== undefined">
          库存：{{ product.stock > 0 ? `${product.stock}件` : '暂时缺货' }}
        </div>
      </div>
    </div>
  </div>
  <div v-else class="loading-box">加载中...</div>
</template>

<style scoped>
.product-detail { max-width: 1200px; margin: 0 auto; padding: 2rem; }
.detail-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 3rem; }
.detail-image img { width: 100%; border-radius: 12px; object-fit: cover; max-height: 500px; }
.product-name { font-size: 1.75rem; font-weight: 700; color: #1a1a1a; }
.product-brand { color: #666; margin: 0.5rem 0; }
.price-row { display: flex; align-items: baseline; gap: 0.75rem; margin: 1rem 0; }
.current-price { font-size: 2rem; font-weight: 700; color: #e60012; }
.original-price { font-size: 1rem; color: #999; text-decoration: line-through; }
.sales { font-size: 0.875rem; color: #888; }
.specs { background: #f8f8f8; padding: 1rem; border-radius: 8px; margin: 1rem 0; color: #555; }
.quantity-row { display: flex; align-items: center; gap: 1rem; margin: 1.5rem 0; }
.quantity-row button { width: 32px; height: 32px; border: 1px solid #ddd; background: #fff; border-radius: 4px; cursor: pointer; font-size: 1rem; }
.qty { font-size: 1.125rem; min-width: 24px; text-align: center; }
.action-row { display: flex; gap: 1rem; margin: 1.5rem 0; }
.btn-cart { flex: 1; padding: 0.875rem; background: #fff; border: 2px solid #FF6B00; color: #FF6B00; border-radius: 8px; font-size: 1rem; font-weight: 600; cursor: pointer; }
.btn-buy { flex: 1; padding: 0.875rem; background: #FF6B00; border: none; color: #fff; border-radius: 8px; font-size: 1rem; font-weight: 600; cursor: pointer; }
.stock-info { color: #888; font-size: 0.875rem; }
.loading-box { text-align: center; padding: 4rem; color: #999; }
@media (max-width: 768px) { .detail-grid { grid-template-columns: 1fr; } }
</style>
