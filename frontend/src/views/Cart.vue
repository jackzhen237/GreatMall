<script setup lang="ts">
import { onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { useCartStore } from '@/stores/useCartStore'

const router = useRouter()
const cartStore = useCartStore()

onMounted(() => cartStore.fetchCart())
</script>

<template>
  <div class="cart-page">
    <h2>购物车</h2>
    <div v-if="!cartStore.items.length" class="empty">购物车是空的，<router-link to="/products">去逛逛</router-link></div>
    <div v-else class="cart-content">
      <div class="cart-items">
        <div v-for="item in cartStore.items" :key="item.id" class="cart-item">
          <input type="checkbox" :checked="cartStore.selectedIds.has(item.id)" @change="cartStore.toggleSelect(item.id)" />
          <img :src="item.productPic || 'https://picsum.photos/80/80'" class="item-pic" />
          <div class="item-info">
            <div class="item-name">{{ item.productName }}</div>
            <div class="item-price">&yen;{{ item.price }}</div>
          </div>
          <div class="qty-ctrl">
            <button @click="cartStore.updateQuantity(item.id, item.quantity - 1)">-</button>
            <span>{{ item.quantity }}</span>
            <button @click="cartStore.updateQuantity(item.id, item.quantity + 1)">+</button>
          </div>
          <div class="item-subtotal">&yen;{{ (item.price * item.quantity).toFixed(2) }}</div>
          <button class="btn-del" @click="cartStore.removeItems([item.id])">删除</button>
        </div>
      </div>
      <div class="cart-summary">
        <div class="summary-row">
          <label><input type="checkbox" @change="($event.target as HTMLInputElement).checked ? cartStore.selectAll() : cartStore.deselectAll()" /> 全选</label>
          <span>已选 {{ cartStore.selectedCount }} 件</span>
          <span class="total">合计: &yen;{{ cartStore.totalPrice.toFixed(2) }}</span>
        </div>
        <button class="btn-checkout" :disabled="cartStore.selectedCount === 0" @click="router.push('/checkout')">去结算</button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.cart-page { max-width: 1000px; margin: 0 auto; padding: 2rem 1.5rem; }
.cart-page h2 { margin-bottom: 1rem; }
.empty { text-align: center; padding: 3rem; color: #999; }
.cart-items { display: flex; flex-direction: column; gap: 0.75rem; }
.cart-item { display: flex; align-items: center; gap: 1rem; padding: 1rem; background: #fff; border: 1px solid #eee; border-radius: 8px; }
.item-pic { width: 80px; height: 80px; border-radius: 8px; object-fit: cover; }
.item-info { flex: 1; }
.item-name { font-weight: 500; margin-bottom: 0.25rem; }
.item-price { color: #e60012; font-weight: 600; }
.qty-ctrl { display: flex; align-items: center; gap: 0.5rem; }
.qty-ctrl button { width: 28px; height: 28px; border: 1px solid #ddd; background: #fff; border-radius: 4px; cursor: pointer; }
.qty-ctrl span { min-width: 24px; text-align: center; }
.item-subtotal { font-weight: 600; min-width: 80px; text-align: right; }
.btn-del { background: none; border: none; color: #ccc; cursor: pointer; font-size: 0.875rem; }
.btn-del:hover { color: #e60012; }
.cart-summary { display: flex; justify-content: space-between; align-items: center; padding: 1rem; background: #fff; border: 1px solid #eee; border-radius: 8px; margin-top: 1rem; }
.summary-row { display: flex; align-items: center; gap: 1.5rem; }
.total { font-size: 1.25rem; font-weight: 700; color: #e60012; }
.btn-checkout { padding: 0.75rem 2rem; background: #FF6B00; color: #fff; border: none; border-radius: 8px; font-size: 1rem; font-weight: 600; cursor: pointer; }
.btn-checkout:disabled { background: #ccc; cursor: not-allowed; }
</style>
