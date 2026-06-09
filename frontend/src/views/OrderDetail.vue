<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getOrderDetail, cancelOrder, confirmReceiveOrder, deleteOrder, paySuccess } from '@/api/order'
import { getOrderMessage } from '@/api/fulfillment'
import OrderChat from './OrderChat.vue'
import { ElMessage } from 'element-plus'

const route = useRoute()
const router = useRouter()
const order = ref<any>(null)
const loading = ref(true)
const deliveryNotify = ref('')

onMounted(async () => {
  try {
    const id = Number(route.params.id)
    const res: any = await getOrderDetail(id)
    order.value = res
    // 查询配送通知
    if (res?.status === 3) {
      try {
        const msgRes: any = await getOrderMessage(id)
        deliveryNotify.value = typeof msgRes === 'string' ? msgRes : (msgRes?.data || msgRes?.message || '')
      } catch { }
    }
  } catch { } finally { loading.value = false }
})

function statusText(s: number) {
  const map: Record<number, string> = { 0: '待付款', 1: '待发货', 2: '配送中', 3: '已完成', 4: '已取消' }
  return map[s] || '未知'
}

async function handleCancel() { if (!order.value) return; await cancelOrder(order.value.id); ElMessage.success('已取消'); order.value.status = 4 }
async function handleConfirm() { if (!order.value) return; await confirmReceiveOrder(order.value.id); ElMessage.success('已确认收货'); order.value.status = 3 }
async function handleDelete() { if (!order.value) return; await deleteOrder(order.value.id); ElMessage.success('已删除'); router.push('/orders') }
async function handlePay() {
  if (!order.value) return
  const sn = order.value.orderSn
  const subject = '商城订单-' + sn
  const amount = order.value.payAmount || order.value.totalAmount
  location.href = `/alipay/webPay?outTradeNo=${sn}&subject=${encodeURIComponent(subject)}&totalAmount=${amount}`
}
</script>

<template>
  <div class="order-detail-page" v-if="!loading && order">
    <div class="order-header">
      <h2>订单详情</h2>
      <span class="status-badge" :class="'s-' + order.status">{{ statusText(order.status) }}</span>
    </div>

    <div class="info-card">
      <div class="info-row"><span>订单编号</span><span>{{ order.id }}</span></div>
      <div class="info-row"><span>创建时间</span><span>{{ order.createTime }}</span></div>
      <div class="info-row" v-if="order.payType"><span>支付方式</span><span>{{ order.payType === 1 ? '支付宝' : '微信支付' }}</span></div>
    </div>

    <div class="items-section" v-if="order.orderItemList?.length">
      <h3>商品信息</h3>
      <div v-for="item in order.orderItemList" :key="item.id" class="item-row">
        <img :src="item.productPic || 'https://picsum.photos/60/60'" />
        <span class="item-name">{{ item.productName }}</span>
        <span>x{{ item.productQuantity }}</span>
        <span class="item-price">&yen;{{ item.productPrice }}</span>
      </div>
    </div>

    <div class="price-card">
      <div class="price-row"><span>商品合计</span><span>&yen;{{ order.totalAmount || order.payAmount }}</span></div>
      <div class="price-row"><span>运费</span><span>&yen;{{ order.freightAmount || 0 }}</span></div>
      <div class="price-row total"><span>实付金额</span><span>&yen;{{ order.payAmount || order.totalAmount }}</span></div>
    </div>

    <div v-if="deliveryNotify" class="notify-card">
      <div class="notify-icon">📦</div>
      <div class="notify-text">{{ deliveryNotify }}</div>
    </div>

    <OrderChat :orderId="order.id" :orderStatus="order.status" />

    <div class="actions">
      <button v-if="order.status === 0" class="btn btn-primary" @click="handlePay">去支付</button>
      <button v-if="order.status === 0" class="btn btn-warn" @click="handleCancel">取消订单</button>
      <button v-if="order.status === 2" class="btn btn-primary" @click="handleConfirm">确认收货</button>
      <button v-if="order.status === 2" class="btn" @click="router.push(`/tracking/${order.id}`)">查看配送</button>
      <button v-if="order.status === 3 || order.status === 4" class="btn btn-del" @click="handleDelete">删除订单</button>
    </div>
  </div>
  <div v-else class="loading-box">加载中...</div>
</template>

<style scoped>
.order-detail-page { max-width: 700px; margin: 0 auto; padding: 2rem 1.5rem; }
.order-header { display: flex; align-items: center; gap: 1rem; margin-bottom: 1.5rem; }
.order-header h2 { margin: 0; }
.status-badge { padding: 0.25rem 0.75rem; border-radius: 4px; font-size: 0.875rem; font-weight: 600; }
.s-0 { background: #FEF3C7; color: #D97706; } .s-1 { background: #DBEAFE; color: #2563EB; }
.s-2 { background: #FFEDD5; color: #C2410C; } .s-3 { background: #D1FAE5; color: #059669; }
.s-4 { background: #F3F4F6; color: #6B7280; }
.info-card, .price-card { background: #fff; border: 1px solid #eee; border-radius: 8px; padding: 1rem; margin-bottom: 1rem; }
.info-row, .price-row { display: flex; justify-content: space-between; padding: 0.4rem 0; font-size: 0.9375rem; }
.total { font-weight: 700; color: #e60012; border-top: 1px solid #f5f5f5; padding-top: 0.5rem; margin-top: 0.25rem; }
.items-section { margin-bottom: 1rem; }
.items-section h3 { margin-bottom: 0.75rem; }
.item-row { display: flex; align-items: center; gap: 0.75rem; padding: 0.5rem 0; border-bottom: 1px solid #f5f5f5; }
.item-row img { width: 60px; height: 60px; border-radius: 6px; object-fit: cover; }
.item-name { flex: 1; }
.item-price { font-weight: 600; }
.actions { display: flex; gap: 0.75rem; margin-top: 1rem; }
.btn { padding: 0.65rem 1.5rem; border: 1px solid #ddd; background: #fff; border-radius: 6px; cursor: pointer; font-size: 0.9375rem; }
.btn-primary { background: #FF6B00; color: #fff; border-color: #FF6B00; }
.btn-warn { border-color: #F59E0B; color: #F59E0B; }
.btn-del { border-color: #ccc; color: #999; }
.notify-card { display: flex; align-items: flex-start; gap: 0.75rem; background: linear-gradient(135deg, #ECFDF5, #D1FAE5); border: 1px solid #6EE7B7; border-radius: 8px; padding: 1rem; margin-bottom: 1rem; }
.notify-icon { font-size: 1.25rem; flex-shrink: 0; }
.notify-text { font-size: 0.9375rem; color: #065F46; line-height: 1.6; }
.loading-box { text-align: center; padding: 4rem; color: #999; }
</style>
