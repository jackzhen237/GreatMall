<script setup lang="ts">
import { ref, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useRiderStore } from '@/stores/useRiderStore'
import { completeDelivery } from '@/api/rider'
import { getRiderOrders, acceptOrder, rejectOrder, getDispatchNotification } from '@/api/grab'
import { ElMessage } from 'element-plus'

const router = useRouter()

const riderStore = useRiderStore()
const activeOrders = ref<any[]>([])
const todayCompleted = ref(0)
const completingOrderId = ref<number | null>(null)
// 派单弹窗
const dispatchOrder = ref<any>(null)
const dispatchCountdown = ref(30)
let dispatchTimer: any = null

async function fetchOrders() {
  try {
    if (!riderStore.riderId) return
    // 同时拉取待发货(1)和配送中(2)的订单，合并到当前配送列表
    const [res1, res2] = await Promise.all([
      getRiderOrders(riderStore.riderId, 1).catch(() => []),
      getRiderOrders(riderStore.riderId, 2).catch(() => [])
    ])
    // status=1 且已分配骑手(deliveryStatus=1)的订单也要显示
    const pending = (res1 || []).filter((o: any) => o.deliveryStatus === 1)
    const delivering = res2 || []
    activeOrders.value = [...pending, ...delivering]
  } catch { }
  try {
    const res: any = await getRiderOrders(riderStore.riderId, 3)
    todayCompleted.value = (res || []).length
  } catch { }
}

onMounted(async () => {
  await riderStore.fetchRiderInfo()
  await fetchOrders()
  // 每秒检查：新派单 + 倒计时
  dispatchTimer = setInterval(checkDispatch, 1000)
})

onUnmounted(() => { clearInterval(dispatchTimer) })

async function checkDispatch() {
  // 倒计时
  if (dispatchOrder.value && dispatchCountdown.value > 0) {
    dispatchCountdown.value--
    if (dispatchCountdown.value <= 0) {
      handleReject(dispatchOrder.value.id)
      return
    }
  }
  // 有弹窗时不重复拉取
  if (dispatchOrder.value) return
  if (!riderStore.isInPool) return
  try {
    const res: any = await getRiderOrders(riderStore.riderId)
    // 匹配派单：status=2+deliveryStatus=1（grabOrder已设置）或 status=1+deliveryStatus=1（assignRider设置的）
    const assigned = (res || []).find((o: any) =>
      (o.status === 2 || o.status === 1) && o.deliveryStatus === 1)
    const alreadyInList = activeOrders.value.find(a => a.id === assigned?.id)
    if (assigned && !alreadyInList) {
      dispatchOrder.value = assigned
      dispatchCountdown.value = 30
      // AI生成个性化派单通知
      try {
        const addr = assigned.receiverProvince + assigned.receiverCity + (assigned.receiverDetailAddress || '')
        const notifyRes: any = await getDispatchNotification(assigned.id, riderStore.riderInfo?.riderName || '骑手', 0, addr)
        if (notifyRes?.message) {
          dispatchOrder.value._aiMsg = notifyRes.message
        }
      } catch { }
    }
  } catch { }
}

async function handleAccept(orderId: number) {
  try {
    await acceptOrder(orderId, riderStore.riderId)
    ElMessage.success('已接受订单，开始配送！')
    dispatchOrder.value = null
    await fetchOrders()
  } catch (e: any) { ElMessage.error(e.message || '操作失败') }
}

async function handleReject(orderId: number) {
  try {
    await rejectOrder(orderId, riderStore.riderId)
    ElMessage.info('已拒绝，订单不会再次推送')
    dispatchOrder.value = null
  } catch (e: any) { ElMessage.error(e.message || '操作失败') }
}

async function togglePool() {
  if (riderStore.isInPool) {
    await riderStore.leavePool()
    ElMessage.info('已下线')
  } else {
    try {
      await riderStore.joinPool()
      ElMessage.success('已上线，开始接单')
    } catch (e: any) {
      ElMessage.error(e.message || '上线失败')
    }
  }
}

async function handleComplete(orderId: number) {
  if (completingOrderId.value) return  // 防重复点击
  completingOrderId.value = orderId
  try {
    const res: any = await completeDelivery(orderId, riderStore.riderId, 25)
    ElMessage.success(res?.message || '配送完成')
    await fetchOrders()  // 从后端重新拉取确认
  } catch (e: any) {
    ElMessage.error(e.message || '配送完成失败')
  } finally {
    completingOrderId.value = null
  }
}
</script>

<template>
  <div class="rider-home">
    <div class="stats-row">
      <div class="stat-card">
        <div class="stat-value">{{ todayCompleted }}</div>
        <div class="stat-label">今日完成</div>
      </div>
      <div class="stat-card">
        <div class="stat-value">{{ activeOrders.length }}</div>
        <div class="stat-label">当前订单</div>
      </div>
      <div class="stat-card">
        <div class="stat-value" :class="{ online: riderStore.isInPool }">{{ riderStore.isInPool ? '在线' : '离线' }}</div>
        <div class="stat-label">接单状态</div>
      </div>
    </div>

    <div class="toggle-area">
      <button class="toggle-btn" :class="{ active: riderStore.isInPool }" @click="togglePool">
        {{ riderStore.isInPool ? '下线休息' : '上线接单' }}
      </button>
      <span v-if="riderStore.isInPool" class="pulse-dot"></span>
      <button class="grab-link" @click="router.push('/rider/grab')">🔥 抢单大厅</button>
    </div>

    <!-- 派单弹窗 -->
    <div v-if="dispatchOrder" class="dispatch-modal">
      <div class="dispatch-card">
        <div class="dispatch-title">🤖 AI 智能履约助手</div>
        <div class="dispatch-ai-msg" v-if="dispatchOrder._aiMsg">{{ dispatchOrder._aiMsg }}</div>
        <div class="dispatch-body" v-else>
          <p>订单 #{{ dispatchOrder.id }}</p>
          <p>📍 {{ dispatchOrder.receiverProvince }}{{ dispatchOrder.receiverCity }}{{ dispatchOrder.receiverDetailAddress }}</p>
          <p>👤 {{ dispatchOrder.receiverName }} | &yen;{{ dispatchOrder.payAmount || dispatchOrder.totalAmount }}</p>
        </div>
        <div class="dispatch-countdown">⏱ {{ dispatchCountdown }}s 后自动拒绝</div>
        <div class="dispatch-actions">
          <button class="btn-accept" :disabled="dispatchCountdown <= 0" @click="handleAccept(dispatchOrder.id)">✅ 接受</button>
          <button class="btn-reject" @click="handleReject(dispatchOrder.id)">❌ 拒绝</button>
        </div>
      </div>
    </div>

    <div class="section">
      <h3>当前配送</h3>
      <div v-if="!activeOrders.length" class="empty">暂无配送订单</div>
      <div v-else class="order-cards">
        <div v-for="o in activeOrders" :key="o.id" class="order-card">
          <div class="order-header">订单 #{{ o.id }} | {{ o.createTime }}</div>
          <div v-if="o.orderItemList" class="order-items">
            <span v-for="item in o.orderItemList.slice(0, 3)" :key="item.id">{{ item.productName }} x{{ item.productQuantity }}</span>
          </div>
          <div class="order-footer">
            <span>&yen;{{ o.payAmount || o.totalAmount }}</span>
            <div class="footer-actions">
              <button class="btn-chat" @click="router.push(`/rider/chat/${o.id}`)">💬 沟通</button>
              <button class="btn-deliver" :disabled="completingOrderId === o.id" @click="handleComplete(o.id)">
                {{ completingOrderId === o.id ? '处理中...' : '完成配送' }}
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.rider-home { max-width: 700px; margin: 0 auto; padding: 2rem 1.5rem; }
.stats-row { display: grid; grid-template-columns: repeat(3, 1fr); gap: 1rem; }
.stat-card { text-align: center; padding: 1.5rem; background: #fff; border-radius: 10px; border: 1px solid #eee; }
.stat-value { font-size: 1.75rem; font-weight: 700; color: #FF6B00; }
.stat-value.online { color: #10B981; }
.stat-label { font-size: 0.8125rem; color: #888; margin-top: 0.25rem; }
.toggle-area { display: flex; align-items: center; gap: 0.75rem; margin: 1.5rem 0; }
.toggle-btn { padding: 0.75rem 2rem; border: none; border-radius: 8px; font-size: 1.125rem; font-weight: 600; cursor: pointer; background: #10B981; color: #fff; }
.toggle-btn.active { background: #EF4444; }
.pulse-dot { width: 12px; height: 12px; border-radius: 50%; background: #10B981; animation: pulse 1.5s infinite; }
@keyframes pulse { 0%,100% { opacity: 1; } 50% { opacity: 0.3; } }
.grab-link { padding: 0.75rem 1.5rem; background: #fff; color: #FF6B00; border: 2px solid #FF6B00; border-radius: 8px; font-size: 1rem; font-weight: 700; cursor: pointer; }
/* 派单弹窗 */
.dispatch-modal { position: fixed; top: 0; left: 0; right: 0; bottom: 0; background: rgba(0,0,0,0.6); display: flex; align-items: center; justify-content: center; z-index: 1000; }
.dispatch-card { background: #fff; border-radius: 12px; padding: 2rem; width: 360px; text-align: center; box-shadow: 0 20px 60px rgba(0,0,0,0.3); }
.dispatch-title { font-size: 1.25rem; font-weight: 700; margin-bottom: 1rem; }
.dispatch-ai-msg { text-align: left; background: linear-gradient(135deg, #EFF6FF, #DBEAFE); border: 1px solid #93C5FD; border-radius: 8px; padding: 0.75rem; margin-bottom: 1rem; font-size: 0.9375rem; line-height: 1.7; color: #1E40AF; }
.dispatch-body { text-align: left; background: #f9f9f9; border-radius: 8px; padding: 0.75rem; margin-bottom: 1rem; font-size: 0.875rem; line-height: 1.6; }
.dispatch-countdown { font-size: 0.875rem; color: #EF4444; font-weight: 600; margin-bottom: 1rem; }
.dispatch-actions { display: flex; gap: 1rem; justify-content: center; }
.btn-accept { padding: 0.75rem 2rem; background: #10B981; color: #fff; border: none; border-radius: 8px; font-size: 1rem; font-weight: 700; cursor: pointer; }
.btn-accept:disabled { background: #ccc; cursor: not-allowed; }
.btn-reject { padding: 0.75rem 2rem; background: #fff; color: #EF4444; border: 2px solid #EF4444; border-radius: 8px; font-size: 1rem; font-weight: 700; cursor: pointer; }
.section { margin-top: 2rem; }
.section h3 { margin-bottom: 0.75rem; }
.empty { text-align: center; padding: 2rem; color: #999; }
.order-card { background: #fff; border: 1px solid #eee; border-radius: 8px; padding: 1rem; margin-bottom: 0.75rem; }
.order-header { font-size: 0.875rem; color: #888; margin-bottom: 0.5rem; }
.order-items { display: flex; gap: 0.5rem; flex-wrap: wrap; font-size: 0.875rem; }
.order-footer { display: flex; justify-content: space-between; align-items: center; margin-top: 0.75rem; padding-top: 0.5rem; border-top: 1px solid #f5f5f5; }
.footer-actions { display: flex; gap: 0.5rem; }
.btn-chat { padding: 0.5rem 0.75rem; background: #fff; color: #FF6B00; border: 1px solid #FF6B00; border-radius: 6px; cursor: pointer; font-size: 0.8125rem; font-weight: 600; }
.btn-deliver { padding: 0.5rem 1rem; background: #FF6B00; color: #fff; border: none; border-radius: 6px; cursor: pointer; font-weight: 600; }
.btn-deliver:disabled { opacity: 0.6; cursor: not-allowed; }
</style>
