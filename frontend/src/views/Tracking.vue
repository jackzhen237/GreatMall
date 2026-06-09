<script setup lang="ts">
import { ref, onMounted, onUnmounted } from 'vue'
import { useRoute } from 'vue-router'
import { getRiderLocation, getOrderDetail } from '@/api/order'

const route = useRoute()
const orderId = Number(route.params.orderId)
const riderLat = ref(0)
const riderLng = ref(0)
const distance = ref('--')
const order = ref<any>(null)
let timer: any = null

onMounted(async () => {
  try { const r: any = await getOrderDetail(orderId); order.value = r } catch { }
  timer = setInterval(async () => {
    try {
      const pos: any = await getRiderLocation(orderId, 31.23, 121.47)
      if (pos) {
        riderLat.value = pos.lat || pos.latitude || 0
        riderLng.value = pos.lng || pos.longitude || 0
        distance.value = pos.distanceText || (pos.distance ? `${pos.distance.toFixed(1)}km` : '--')
      }
    } catch { }
  }, 5000)
})

onUnmounted(() => clearInterval(timer))
</script>

<template>
  <div class="tracking-page">
    <h2>配送追踪</h2>
    <div v-if="order" class="order-summary">
      <span>订单 {{ orderId }}</span>
      <span class="status-badge">配送中</span>
      <span>距离: {{ distance }}</span>
    </div>

    <div class="map-mock">
      <div class="map-bg">
        <div class="user-dot" title="我的位置">📍</div>
        <div class="rider-dot" :style="{
          left: `${50 + (riderLng - 121.47) * 2000}px`,
          top: `${250 - (riderLat - 31.23) * 2000}px`
        }" title="骑手位置">🏍️</div>
        <div class="map-path"></div>
      </div>
    </div>

    <div class="timeline">
      <div class="tl-item done">
        <div class="tl-dot">✓</div>
        <div class="tl-text">订单已支付</div>
      </div>
      <div class="tl-item done">
        <div class="tl-dot">✓</div>
        <div class="tl-text">商家已接单</div>
      </div>
      <div class="tl-item active">
        <div class="tl-dot">▶</div>
        <div class="tl-text">骑手配送中</div>
      </div>
      <div class="tl-item">
        <div class="tl-dot">○</div>
        <div class="tl-text">送达</div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.tracking-page { max-width: 700px; margin: 0 auto; padding: 2rem 1.5rem; }
.tracking-page h2 { margin-bottom: 1rem; }
.order-summary { display: flex; gap: 1rem; align-items: center; margin-bottom: 1rem; padding: 0.75rem; background: #fff; border-radius: 8px; border: 1px solid #eee; }
.status-badge { background: #FFEDD5; color: #C2410C; padding: 0.15rem 0.5rem; border-radius: 4px; font-size: 0.8125rem; font-weight: 600; }
.map-mock { margin-bottom: 1.5rem; }
.map-bg { height: 300px; background: linear-gradient(135deg, #e3f2fd 0%, #f3e5f5 50%, #fff3e0 100%); border-radius: 12px; position: relative; overflow: hidden; border: 2px solid #eee; }
.user-dot { position: absolute; left: 30px; bottom: 80px; font-size: 2rem; animation: pulse 2s infinite; }
.rider-dot { position: absolute; font-size: 2rem; transition: all 4s ease; }
.map-path { position: absolute; left: 30px; bottom: 80px; width: 200px; height: 2px; background: #FF6B00; transform: rotate(-30deg); transform-origin: left center; opacity: 0.5; }
@keyframes pulse { 0%,100% { transform: scale(1); } 50% { transform: scale(1.15); } }
.timeline { display: flex; flex-direction: column; gap: 0; }
.tl-item { display: flex; align-items: center; gap: 1rem; padding: 0.75rem 0; }
.tl-dot { width: 28px; height: 28px; border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 0.875rem; }
.tl-item.done .tl-dot { background: #10B981; color: #fff; }
.tl-item.active .tl-dot { background: #FF6B00; color: #fff; animation: pulse 1.5s infinite; }
.tl-item:not(.done):not(.active) .tl-dot { background: #e5e7eb; color: #9ca3af; }
.tl-text { font-size: 0.9375rem; }
.tl-item.done .tl-text { color: #10B981; }
.tl-item.active .tl-text { color: #FF6B00; font-weight: 600; }
</style>
