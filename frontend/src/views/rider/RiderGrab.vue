<script setup lang="ts">
import { ref, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useRiderStore } from '@/stores/useRiderStore'
import { getGrabableOrders, grabOrder, getRiderOrders } from '@/api/grab'
import { getDispatchContext } from '@/api/grab'
import { ElMessage } from 'element-plus'

const router = useRouter()
const riderStore = useRiderStore()
const grabOrders = ref<any[]>([])
const dispatchingOrders = ref<any[]>([])  // AI 派单中
const myOrders = ref<any[]>([])
const grabbing = ref<number | null>(null)
const loading = ref(false)
let refreshTimer: any = null

onMounted(async () => {
  await riderStore.fetchRiderInfo()
  fetchData()
  refreshTimer = setInterval(fetchData, 10000) // 10秒自动刷新
})

onUnmounted(() => { clearInterval(refreshTimer) })

async function fetchData() {
  loading.value = true
  try {
    const [grabRes, myRes]: any[] = await Promise.all([
      getGrabableOrders(20),
      getRiderOrders(riderStore.riderId).catch(() => [])
    ])
    const all = grabRes || []
    myOrders.value = myRes || []

    // 分类：查询每个订单的调度上下文
    const dispatching: any[] = []
    const grabbable: any[] = []
    for (const o of all) {
      try {
        const ctx: any = await getDispatchContext(o.id)
        if (ctx && (ctx.level === '1' || ctx.level === '2')) {
          o._dispatchCtx = ctx
          dispatching.push(o)
        } else {
          o._dispatchCtx = ctx
          grabbable.push(o)
        }
      } catch {
        grabbable.push(o)
      }
    }
    dispatchingOrders.value = dispatching
    grabOrders.value = grabbable
  } catch { }
  loading.value = false
}

async function handleGrab(orderId: number) {
  grabbing.value = orderId
  try {
    await grabOrder(orderId, riderStore.riderId)
    ElMessage.success('抢单成功！')
    fetchData()
  } catch (e: any) {
    ElMessage.error(e.message || '抢单失败，订单可能已被其他骑手抢走')
    fetchData() // 刷新列表
  } finally { grabbing.value = null }
}

function statusText(s: number) {
  const map: Record<number, string> = { 0: '待付款', 1: '待发货', 2: '配送中', 3: '已完成', 4: '已取消' }
  return map[s] || '未知'
}
</script>

<template>
  <div class="grab-hall">
    <div class="hall-header">
      <h2>🔔 抢单大厅</h2>
      <span class="auto-refresh">{{ loading ? '刷新中...' : '10秒自动刷新' }}</span>
    </div>

    <!-- 我的订单 -->
    <div v-if="myOrders.length" class="section">
      <h3>📋 我的订单</h3>
      <div v-for="o in myOrders" :key="o.id" class="order-card mine">
        <div class="order-top">
          <span class="order-id">#{{ o.id }}</span>
          <span class="status-badge" :class="'s-' + o.status">{{ statusText(o.status) }}</span>
        </div>
        <div class="order-info">
          <span>📍 {{ o.receiverProvince }}{{ o.receiverCity }}{{ o.receiverDetailAddress }}</span>
        </div>
        <div class="order-actions">
          <button class="btn-chat" @click="router.push(`/rider/chat/${o.id}`)">💬 沟通</button>
          <button v-if="o.status === 2" class="btn-go" @click="router.push('/rider')">去配送</button>
        </div>
      </div>
    </div>

    <!-- AI派单中的订单 -->
    <div v-if="dispatchingOrders.length" class="section">
      <h3>🤖 AI 智能派单中（{{ dispatchingOrders.length }}单）</h3>
      <div v-for="o in dispatchingOrders" :key="o.id" class="order-card dispatching">
        <div class="order-top">
          <span class="order-id">#{{ o.id }}</span>
          <span class="level-badge l-{{ o._dispatchCtx?.level }}">Level {{ o._dispatchCtx?.level }}</span>
          <span class="order-time">{{ o.createTime }}</span>
        </div>
        <div class="order-info">
          <span>📍 {{ o.receiverProvince }}{{ o.receiverCity }}{{ o.receiverDetailAddress }}</span>
        </div>
        <div class="order-hint">
          ⏳ AI 正在为订单匹配最优骑手，若被拒将自动降级
        </div>
      </div>
    </div>

    <!-- 可抢订单 -->
    <div class="section">
      <h3>🔥 自由抢单区（{{ grabOrders.length }}单）</h3>
      <div v-if="!grabOrders.length" class="empty">暂无待抢订单，请稍后刷新</div>
      <div v-for="o in grabOrders" :key="o.id" class="order-card">
        <div class="order-top">
          <span class="order-id">#{{ o.id }}</span>
          <span class="order-time">{{ o.createTime }}</span>
          <span class="amount">&yen;{{ o.payAmount || o.totalAmount }}</span>
        </div>
        <div class="order-info">
          <span>📍 {{ o.receiverProvince }}{{ o.receiverCity }}{{ o.receiverDetailAddress }}</span>
        </div>
        <div class="order-footer-row">
          <span class="receiver">👤 {{ o.receiverName }}</span>
          <button class="btn-grab" :disabled="grabbing === o.id" @click="handleGrab(o.id)">
            {{ grabbing === o.id ? '抢单中...' : '🔥 抢单' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.grab-hall { max-width: 700px; margin: 0 auto; padding: 1.5rem; }
.hall-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 1rem; }
.hall-header h2 { margin: 0; }
.auto-refresh { font-size: 0.75rem; color: #999; }
.section { margin-bottom: 1.5rem; }
.section h3 { margin-bottom: 0.75rem; font-size: 1rem; }
.empty { text-align: center; padding: 2rem; color: #999; font-size: 0.875rem; background: #fafafa; border-radius: 8px; }
.order-card { background: #fff; border: 1px solid #eee; border-radius: 8px; padding: 0.75rem 1rem; margin-bottom: 0.5rem; }
.order-card.mine { border-left: 3px solid #10B981; }
.order-card.dispatching { border-left: 3px solid #3B82F6; background: #F8FAFC; }
.order-hint { font-size: 0.75rem; color: #3B82F6; margin-top: 0.35rem; }
.level-badge { padding: 0.1rem 0.4rem; border-radius: 3px; font-size: 0.6875rem; font-weight: 700; }
.l-1 { background: #DBEAFE; color: #1D4ED8; }
.l-2 { background: #FEF3C7; color: #B45309; }
.l-3 { background: #FEE2E2; color: #B91C1C; }
.order-top { display: flex; gap: 0.75rem; align-items: center; margin-bottom: 0.35rem; }
.order-id { font-weight: 700; }
.order-time { font-size: 0.75rem; color: #999; margin-left: auto; }
.amount { font-weight: 600; color: #FF6B00; }
.order-info { font-size: 0.8125rem; color: #666; margin-bottom: 0.5rem; }
.order-footer-row { display: flex; justify-content: space-between; align-items: center; }
.receiver { font-size: 0.8125rem; color: #888; }
.status-badge { padding: 0.15rem 0.5rem; border-radius: 4px; font-size: 0.75rem; font-weight: 600; }
.s-2 { background: #FFEDD5; color: #C2410C; }
.s-3 { background: #D1FAE5; color: #059669; }
.order-actions { display: flex; gap: 0.5rem; margin-top: 0.5rem; }
.btn-grab { padding: 0.5rem 1.25rem; background: linear-gradient(135deg, #FF6B00, #FF8C33); color: #fff; border: none; border-radius: 20px; font-weight: 700; cursor: pointer; font-size: 0.875rem; }
.btn-grab:disabled { background: #ccc; cursor: not-allowed; }
.btn-chat { padding: 0.35rem 0.75rem; border: 1px solid #10B981; color: #10B981; background: #fff; border-radius: 6px; font-size: 0.8125rem; cursor: pointer; }
.btn-go { padding: 0.35rem 0.75rem; background: #FF6B00; color: #fff; border: none; border-radius: 6px; font-size: 0.8125rem; cursor: pointer; }
</style>
