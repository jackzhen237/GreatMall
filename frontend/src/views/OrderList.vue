<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { getOrderList, cancelOrder, confirmReceiveOrder, deleteOrder } from '@/api/order'
import { ElMessage, ElMessageBox } from 'element-plus'

const router = useRouter()
const orders = ref<any[]>([])
const activeTab = ref<number | string>('all')
const loading = ref(false)

const statusTabs = [
  { label: '全部', value: 'all' },
  { label: '待付款', value: 0 },
  { label: '待发货', value: 1 },
  { label: '配送中', value: 2 },
  { label: '已完成', value: 3 },
  { label: '已取消', value: 4 },
]

onMounted(() => fetchOrders())

async function fetchOrders() {
  loading.value = true
  try {
    const status = activeTab.value === 'all' ? undefined : Number(activeTab.value)
    const res: any = await getOrderList({ status, pageNum: 1, pageSize: 50 })
    orders.value = res?.list || res || []
  } catch { } finally { loading.value = false }
}

async function handleCancel(id: number) {
  try { await ElMessageBox.confirm('确认取消该订单？', '提示', { type: 'warning' }) } catch { return }
  await cancelOrder(id)
  ElMessage.success('已取消')
  fetchOrders()
}

async function handleConfirm(id: number) {
  await confirmReceiveOrder(id)
  ElMessage.success('已确认收货')
  fetchOrders()
}

async function handleDelete(id: number) {
  await deleteOrder(id)
  ElMessage.success('已删除')
  fetchOrders()
}

function statusText(s: number) {
  const map: Record<number, string> = { 0: '待付款', 1: '待发货', 2: '配送中', 3: '已完成', 4: '已取消' }
  return map[s] || '未知'
}
</script>

<template>
  <div class="order-list-page">
    <h2>我的订单</h2>
    <el-tabs v-model="activeTab" @tab-change="fetchOrders">
      <el-tab-pane v-for="tab in statusTabs" :key="tab.value" :label="tab.label" :name="tab.value" />
    </el-tabs>
    <div v-if="loading" class="status-box">加载中...</div>
    <div v-else-if="!orders.length" class="status-box">暂无订单</div>
    <div v-else class="order-cards">
      <div v-for="o in orders" :key="o.id" class="order-card" @click="router.push(`/order/${o.id}`)">
        <div class="order-header">
          <span>订单号: {{ o.id }}</span>
          <span class="order-status" :class="'status-' + o.status">{{ statusText(o.status) }}</span>
          <span>{{ o.createTime }}</span>
        </div>
        <div class="order-body">
          <div v-if="o.orderItemList" v-for="item in o.orderItemList.slice(0, 3)" :key="item.id" class="order-item">
            <img :src="item.productPic || 'https://picsum.photos/60/60'" />
            <span>{{ item.productName }}</span>
            <span>x{{ item.productQuantity }}</span>
            <span>&yen;{{ item.productPrice }}</span>
          </div>
        </div>
        <div class="order-footer">
          <span>共 {{ o.orderItemList?.length || 0 }} 件 &yen;{{ o.totalAmount || o.payAmount }}</span>
          <div class="order-actions" @click.stop>
            <button v-if="o.status === 0" class="btn-sm btn-warn" @click="handleCancel(o.id)">取消</button>
            <button v-if="o.status === 2" class="btn-sm btn-primary" @click="handleConfirm(o.id)">确认收货</button>
            <button v-if="o.status === 2" class="btn-sm" @click="router.push(`/tracking/${o.id}`)">追踪</button>
            <button v-if="o.status === 3 || o.status === 4" class="btn-sm btn-del" @click="handleDelete(o.id)">删除</button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.order-list-page { max-width: 900px; margin: 0 auto; padding: 2rem 1.5rem; }
.order-list-page h2 { margin-bottom: 1rem; }
.status-box { text-align: center; padding: 3rem; color: #999; }
.order-cards { display: flex; flex-direction: column; gap: 1rem; }
.order-card { background: #fff; border: 1px solid #eee; border-radius: 8px; padding: 1rem; cursor: pointer; transition: box-shadow 0.2s; }
.order-card:hover { box-shadow: 0 2px 12px rgba(0,0,0,0.06); }
.order-header { display: flex; gap: 1.5rem; font-size: 0.875rem; color: #888; margin-bottom: 0.75rem; }
.order-status { font-weight: 600 !important; }
.status-0 { color: #F59E0B; } .status-1 { color: #3B82F6; } .status-2 { color: #FF6B00; } .status-3 { color: #10B981; } .status-4 { color: #9CA3AF; }
.order-item { display: flex; align-items: center; gap: 0.75rem; padding: 0.4rem 0; }
.order-item img { width: 60px; height: 60px; border-radius: 6px; object-fit: cover; }
.order-item span:nth-child(2) { flex: 1; }
.order-footer { display: flex; justify-content: space-between; align-items: center; margin-top: 0.75rem; padding-top: 0.75rem; border-top: 1px solid #f5f5f5; }
.order-actions { display: flex; gap: 0.5rem; }
.btn-sm { padding: 0.35rem 0.75rem; border: 1px solid #ddd; background: #fff; border-radius: 4px; cursor: pointer; font-size: 0.8125rem; }
.btn-primary { border-color: #FF6B00; color: #FF6B00; }
.btn-warn { border-color: #F59E0B; color: #F59E0B; }
.btn-del { border-color: #ccc; color: #999; }
</style>
