<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import api from '@/api/index'

const route = useRoute()
const router = useRouter()
const status = ref<'loading' | 'success' | 'fail'>('loading')
const orderId = ref('')

onMounted(async () => {
  const outTradeNo = route.query.out_trade_no as string
  const tradeNo = route.query.trade_no as string
  orderId.value = route.query.orderId as string || ''

  if (!outTradeNo || !tradeNo) {
    status.value = 'fail'
    return
  }

  try {
    await api.post('/order/payCallback', null, { params: { outTradeNo, tradeNo } })
    status.value = 'success'
    ElMessage.success('支付成功')
  } catch {
    status.value = 'fail'
    ElMessage.error('支付确认失败')
  }
})
</script>

<template>
  <div class="pay-result">
    <div v-if="status === 'loading'" class="state loading">
      <div class="spinner"></div>
      <p>支付确认中...</p>
    </div>
    <div v-else-if="status === 'success'" class="state success">
      <div class="icon">&#10004;</div>
      <p>支付成功！</p>
      <button class="btn" @click="router.push('/orders')">查看订单</button>
    </div>
    <div v-else class="state fail">
      <div class="icon">&#10008;</div>
      <p>支付确认失败</p>
      <button class="btn" @click="router.push('/orders')">返回订单列表</button>
    </div>
  </div>
</template>

<style scoped>
.pay-result { max-width: 400px; margin: 4rem auto; text-align: center; }
.state { padding: 2rem; }
.icon { font-size: 3rem; margin-bottom: 1rem; }
.success .icon { color: #10B981; }
.fail .icon { color: #EF4444; }
.spinner { width: 40px; height: 40px; border: 3px solid #e5e7eb; border-top-color: #FF6B00; border-radius: 50%; animation: spin 0.8s linear infinite; margin: 0 auto 1rem; }
@keyframes spin { to { transform: rotate(360deg); } }
.btn { margin-top: 1rem; padding: 0.65rem 2rem; background: #FF6B00; color: #fff; border: none; border-radius: 6px; font-size: 1rem; cursor: pointer; }
</style>
