<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { getRiderOrders } from '@/api/grab'
import { completeDelivery } from '@/api/rider'
import { useRiderStore } from '@/stores/useRiderStore'
import { ElMessage } from 'element-plus'

const router = useRouter()
const riderStore = useRiderStore()
const orders = ref<any[]>([])
const loading = ref(false)
const completingOrderId = ref<number | null>(null)

onMounted(fetchOrders)

async function fetchOrders() {
  loading.value = true
  try {
    if (!riderStore.riderId) return
    // 拉取骑手自己的配送中 + 已完成订单
    const [active, done] = await Promise.all([
      getRiderOrders(riderStore.riderId, 2),
      getRiderOrders(riderStore.riderId, 3)
    ])
    orders.value = [...(active || []), ...(done || [])]
  } catch { } finally { loading.value = false }
}

function statusText(s: number) {
  const map: Record<number, string> = { 0: '待付款', 1: '待发货', 2: '配送中', 3: '已完成', 4: '已取消' }
  return map[s] || '未知'
}

async function handleComplete(orderId: number) {
  if (completingOrderId.value) return
  completingOrderId.value = orderId
  try {
    const res: any = await completeDelivery(orderId, riderStore.riderId, 25)
    ElMessage.success(res?.message || '配送完成')
    fetchOrders()
  } catch (e: any) {
    ElMessage.error(e.message || '配送完成失败')
  } finally {
    completingOrderId.value = null
  }
}

async function handleReport(_orderId: number) {
  ElMessage.info('已上报异常')
}
</script>

<template>
  <div class="rider-orders-page">
    <h2>订单管理</h2>
    <div v-if="loading" class="loading">加载中...</div>
    <div v-else-if="!orders.length" class="empty">暂无订单</div>
    <div v-else class="order-cards">
      <div v-for="o in orders" :key="o.id" class="order-card">
        <div class="order-header">
          <span>#{{ o.id }}</span>
          <span class="status-badge" :class="'s-' + o.status">{{ statusText(o.status) }}</span>
          <span>{{ o.createTime }}</span>
        </div>
        <div class="order-body">
          <div v-if="o.orderItemList" v-for="item in o.orderItemList.slice(0, 3)" :key="item.id">
            {{ item.productName }} x{{ item.productQuantity }} &yen;{{ item.productPrice }}
          </div>
        </div>
        <div class="order-footer">
          <span>&yen;{{ o.payAmount || o.totalAmount }}</span>
          <div class="actions">
            <button v-if="o.status === 2" class="btn btn-chat" @click="router.push(`/rider/chat/${o.id}`)">💬 沟通</button>
            <button v-if="o.status === 2" class="btn" :disabled="completingOrderId === o.id" @click="handleComplete(o.id)">
              {{ completingOrderId === o.id ? '处理中...' : '完成配送' }}
            </button>
            <button v-if="o.status === 2" class="btn btn-warn" @click="handleReport(o.id)">上报异常</button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.rider-orders-page { max-width: 700px; margin: 0 auto; padding: 2rem 1.5rem; }
.rider-orders-page h2 { margin-bottom: 1rem; }
.loading, .empty { text-align: center; padding: 3rem; color: #999; }
.order-card { background: #fff; border: 1px solid #eee; border-radius: 8px; padding: 1rem; margin-bottom: 0.75rem; }
.order-header { display: flex; gap: 1rem; font-size: 0.8125rem; color: #888; margin-bottom: 0.5rem; }
.status-badge { font-weight: 600; }
.s-0 { color: #F59E0B; } .s-1 { color: #3B82F6; } .s-2 { color: #FF6B00; } .s-3 { color: #10B981; } .s-4 { color: #9CA3AF; }
.order-body { font-size: 0.875rem; }
.order-footer { display: flex; justify-content: space-between; align-items: center; margin-top: 0.5rem; padding-top: 0.5rem; border-top: 1px solid #f5f5f5; }
.actions { display: flex; gap: 0.5rem; }
.btn { padding: 0.35rem 0.75rem; border: 1px solid #FF6B00; color: #FF6B00; background: #fff; border-radius: 4px; cursor: pointer; font-size: 0.8125rem; }
.btn:disabled { opacity: 0.5; cursor: not-allowed; }
.btn-chat { border-color: #10B981; color: #10B981; }
.btn-warn { border-color: #EF4444; color: #EF4444; }
</style>
