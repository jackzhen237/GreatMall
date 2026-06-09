<script setup lang="ts">
import { useRouter } from 'vue-router'
import { useCartStore } from '@/stores/useCartStore'
const router = useRouter()
const cartStore = useCartStore()

const props = defineProps<{ product: any }>()

function goDetail() {
  const id = props.product.id || props.product.productId
  if (id) router.push(`/product/${id}`)
}

function addToCart(e: Event) {
  e.stopPropagation()
  const p = props.product
  cartStore.addToCart({
    productId: p.id || p.productId,
    productName: p.name || p.productName,
    productPic: p.pic || p.productPic,
    price: p.price || p.productPrice,
    quantity: 1,
  })
}
</script>

<template>
  <div class="product-card" @click="goDetail">
    <div class="card-image">
      <img :src="product.pic || product.productPic || 'https://picsum.photos/300/300'" :alt="product.name" />
      <div v-if="product.newStatus === 1" class="tag-new">NEW</div>
    </div>
    <div class="card-info">
      <div class="product-name">{{ product.name || product.productName }}</div>
      <div class="brand-row" v-if="product.brandName">{{ product.brandName }}</div>
      <div class="price-row">
        <span class="price">&yen;{{ product.price || product.productPrice }}</span>
        <span class="sale" v-if="product.sale">已售{{ product.sale }}</span>
      </div>
      <button class="add-btn" @click="addToCart">加入购物车</button>
    </div>
  </div>
</template>

<style scoped>
.product-card { background: #fff; border-radius: 12px; overflow: hidden; border: 1px solid #eee; cursor: pointer; transition: all 0.3s; }
.product-card:hover { transform: translateY(-4px); box-shadow: 0 8px 24px rgba(0,0,0,0.1); }
.card-image { position: relative; padding-top: 100%; overflow: hidden; }
.card-image img { position: absolute; top: 0; left: 0; width: 100%; height: 100%; object-fit: cover; transition: transform 0.3s; }
.product-card:hover .card-image img { transform: scale(1.08); }
.tag-new { position: absolute; top: 0.5rem; left: 0.5rem; background: #10B981; color: #fff; padding: 0.15rem 0.5rem; border-radius: 4px; font-size: 0.6875rem; font-weight: 700; }
.card-info { padding: 0.75rem; }
.product-name { font-size: 0.9375rem; font-weight: 600; color: #1a1a1a; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; margin-bottom: 0.25rem; }
.brand-row { font-size: 0.75rem; color: #888; margin-bottom: 0.5rem; }
.price-row { display: flex; align-items: baseline; gap: 0.5rem; margin-bottom: 0.5rem; }
.price { font-size: 1.25rem; font-weight: 700; color: #e60012; }
.sale { font-size: 0.75rem; color: #999; }
.add-btn { width: 100%; padding: 0.5rem; background: #fff; border: 2px solid #FF6B00; color: #FF6B00; border-radius: 6px; font-size: 0.875rem; font-weight: 600; cursor: pointer; transition: all 0.2s; }
.add-btn:hover { background: #FF6B00; color: #fff; }
</style>
