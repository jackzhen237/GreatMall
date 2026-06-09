<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { getOrderList } from '@/api/order'
import { getUserList, updateUserStatus, deleteUser } from '@/api/admin'
import { getProductList, updateProductPublish, updateProductDelete } from '@/api/admin'

const activeTab = ref('orders')

// 订单
const orders = ref<any[]>([])
const orderLoading = ref(false)

// 用户
const users = ref<any[]>([])
const userKeyword = ref('')
const userLoading = ref(false)

// 商品
const products = ref<any[]>([])
const prodKeyword = ref('')
const prodLoading = ref(false)

onMounted(() => {
  fetchOrders()
  fetchUsers()
  fetchProducts()
})

async function fetchOrders() {
  orderLoading.value = true
  try {
    const res: any = await getOrderList({ pageNum: 1, pageSize: 100 })
    orders.value = res?.list || res || []
  } catch { } finally { orderLoading.value = false }
}

async function fetchUsers() {
  userLoading.value = true
  try {
    const res: any = await getUserList({ keyword: userKeyword.value, pageNum: 1, pageSize: 100 })
    users.value = res?.list || res?.data?.list || []
  } catch { } finally { userLoading.value = false }
}

async function fetchProducts() {
  prodLoading.value = true
  try {
    const res: any = await getProductList({ keyword: prodKeyword.value, pageNum: 1, pageSize: 100 })
    products.value = res?.list || res?.data?.list || []
  } catch { } finally { prodLoading.value = false }
}

async function onBanUser(user: any) {
  const newStatus = user.status === 1 ? 0 : 1
  try {
    await updateUserStatus(user.id, newStatus)
    user.status = newStatus
  } catch { }
}

async function onDeleteUser(user: any) {
  if (!confirm(`确定删除用户 ${user.username}？`)) return
  try {
    await deleteUser(user.id)
    users.value = users.value.filter(u => u.id !== user.id)
  } catch { }
}

async function onTogglePublish(prod: any) {
  const newStatus = prod.publishStatus === 1 ? 0 : 1
  try {
    await updateProductPublish([prod.id], newStatus)
    prod.publishStatus = newStatus
  } catch { }
}

async function onDeleteProduct(prod: any) {
  if (!confirm(`确定删除商品 ${prod.name}？`)) return
  try {
    await updateProductDelete([prod.id], 1)
    products.value = products.value.filter(p => p.id !== prod.id)
  } catch { }
}

function orderStatus(s: number) {
  const m: Record<number, string> = { 0: '待付款', 1: '待发货', 2: '配送中', 3: '已完成', 4: '已取消' }
  return m[s] || '未知'
}
</script>

<template>
  <div class="admin-page">
    <aside class="sidebar">
      <div class="logo">🛒 管理后台</div>
      <ul>
        <li :class="{ active: activeTab === 'orders' }" @click="activeTab = 'orders'">📦 订单管理</li>
        <li :class="{ active: activeTab === 'users' }" @click="activeTab = 'users'">👤 用户管理</li>
        <li :class="{ active: activeTab === 'products' }" @click="activeTab = 'products'">📋 商品管理</li>
        <li :class="{ active: activeTab === 'system' }" @click="activeTab = 'system'">⚙ 系统状态</li>
      </ul>
    </aside>

    <main class="main">

      <!-- ============ 订单管理 ============ -->
      <div v-if="activeTab === 'orders'">
        <h2>订单管理</h2>
        <div v-if="orderLoading">加载中...</div>
        <table v-else-if="orders.length" class="table">
          <thead><tr><th>ID</th><th>用户</th><th>金额</th><th>状态</th><th>时间</th></tr></thead>
          <tbody>
            <tr v-for="o in orders" :key="o.id">
              <td>{{ o.id }}</td>
              <td>{{ o.memberUsername || o.memberId || '--' }}</td>
              <td>¥{{ o.payAmount || o.totalAmount }}</td>
              <td><span class="tag" :class="'os-' + o.status">{{ orderStatus(o.status) }}</span></td>
              <td>{{ o.createTime }}</td>
            </tr>
          </tbody>
        </table>
        <div v-else class="empty">暂无订单</div>
      </div>

      <!-- ============ 用户管理 ============ -->
      <div v-if="activeTab === 'users'">
        <h2>用户管理</h2>
        <div class="toolbar">
          <input v-model="userKeyword" placeholder="搜索用户名" class="search" @keyup.enter="fetchUsers" />
          <button class="btn" @click="fetchUsers">搜索</button>
        </div>
        <div v-if="userLoading">加载中...</div>
        <table v-else-if="users.length" class="table">
          <thead><tr><th>ID</th><th>用户名</th><th>昵称</th><th>邮箱</th><th>状态</th><th>创建时间</th><th>操作</th></tr></thead>
          <tbody>
            <tr v-for="u in users" :key="u.id">
              <td>{{ u.id }}</td>
              <td>{{ u.username }}</td>
              <td>{{ u.nickName || '--' }}</td>
              <td>{{ u.email || '--' }}</td>
              <td><span class="tag" :class="u.status === 1 ? 'bad' : 'good'">{{ u.status === 1 ? '已封禁' : '正常' }}</span></td>
              <td>{{ u.createTime }}</td>
              <td class="actions">
                <button class="btn-sm warn" @click="onBanUser(u)">{{ u.status === 1 ? '解封' : '封禁' }}</button>
                <button class="btn-sm danger" @click="onDeleteUser(u)">删除</button>
              </td>
            </tr>
          </tbody>
        </table>
        <div v-else class="empty">暂无用户</div>
      </div>

      <!-- ============ 商品管理 ============ -->
      <div v-if="activeTab === 'products'">
        <h2>商品管理</h2>
        <div class="toolbar">
          <input v-model="prodKeyword" placeholder="搜索商品名" class="search" @keyup.enter="fetchProducts" />
          <button class="btn" @click="fetchProducts">搜索</button>
        </div>
        <div v-if="prodLoading">加载中...</div>
        <table v-else-if="products.length" class="table">
          <thead><tr><th>ID</th><th>商品名</th><th>品牌</th><th>价格</th><th>库存</th><th>上架</th><th>操作</th></tr></thead>
          <tbody>
            <tr v-for="p in products" :key="p.id">
              <td>{{ p.id }}</td>
              <td>{{ p.name }}</td>
              <td>{{ p.brandName || '--' }}</td>
              <td>¥{{ p.price }}</td>
              <td>{{ p.stock }}</td>
              <td><span class="tag" :class="p.publishStatus === 1 ? 'good' : 'bad'">{{ p.publishStatus === 1 ? '是' : '否' }}</span></td>
              <td class="actions">
                <button class="btn-sm" @click="onTogglePublish(p)">{{ p.publishStatus === 1 ? '下架' : '上架' }}</button>
                <button class="btn-sm danger" @click="onDeleteProduct(p)">删除</button>
              </td>
            </tr>
          </tbody>
        </table>
        <div v-else class="empty">暂无商品</div>
      </div>

      <!-- ============ 系统状态 ============ -->
      <div v-if="activeTab === 'system'">
        <h2>系统状态</h2>
        <div class="stats">
          <div class="stat-card"><div class="stat-num">{{ orders.length }}</div><div class="stat-label">订单总数</div></div>
          <div class="stat-card"><div class="stat-num">{{ users.length }}</div><div class="stat-label">用户总数</div></div>
          <div class="stat-card"><div class="stat-num">{{ products.length }}</div><div class="stat-label">商品总数</div></div>
          <div class="stat-card"><div class="stat-num">{{ orders.filter(o => o.status === 2).length }}</div><div class="stat-label">配送中</div></div>
        </div>
      </div>

    </main>
  </div>
</template>

<style scoped>
.admin-page { display: flex; min-height: 100vh; padding-top: 70px; }
.sidebar { width: 220px; background: #1f2937; color: #fff; padding: 1rem 0; flex-shrink: 0; }
.logo { padding: 1rem 1.5rem; font-size: 1.125rem; font-weight: 700; border-bottom: 1px solid #374151; margin-bottom: 0.5rem; }
.sidebar ul { list-style: none; padding: 0; }
.sidebar li { padding: 0.75rem 1.5rem; cursor: pointer; color: #9ca3af; font-size: 0.9375rem; transition: all 0.2s; }
.sidebar li:hover, .sidebar li.active { color: #fff; background: #374151; }
.main { flex: 1; padding: 2rem; background: #f9fafb; min-width: 0; }
.main h2 { margin-bottom: 1rem; }

.toolbar { display: flex; gap: 0.5rem; margin-bottom: 1rem; }
.search { padding: 0.5rem 0.75rem; border: 1px solid #ddd; border-radius: 6px; width: 240px; font-size: 0.9375rem; outline: none; }
.search:focus { border-color: #FF6B00; }
.btn { padding: 0.5rem 1rem; background: #FF6B00; color: #fff; border: none; border-radius: 6px; cursor: pointer; font-size: 0.9375rem; }
.btn:hover { background: #E55D00; }

.table { width: 100%; border-collapse: collapse; background: #fff; border-radius: 8px; overflow: hidden; }
.table th, .table td { padding: 0.75rem 1rem; text-align: left; border-bottom: 1px solid #f3f4f6; font-size: 0.9375rem; white-space: nowrap; }
.table th { background: #f9fafb; font-weight: 600; color: #6b7280; }
.table tbody tr:hover { background: #fafafa; }

.tag { padding: 0.15rem 0.5rem; border-radius: 4px; font-size: 0.8125rem; font-weight: 600; }
.good { background: #D1FAE5; color: #059669; }
.bad { background: #FEE2E2; color: #DC2626; }
.os-0 { background: #FEF3C7; color: #D97706; }
.os-1 { background: #DBEAFE; color: #2563EB; }
.os-2 { background: #FFEDD5; color: #C2410C; }
.os-3 { background: #D1FAE5; color: #059669; }
.os-4 { background: #F3F4F6; color: #6B7280; }

.actions { display: flex; gap: 0.25rem; }
.btn-sm { padding: 0.3rem 0.6rem; border: 1px solid #ddd; background: #fff; border-radius: 4px; cursor: pointer; font-size: 0.8125rem; }
.btn-sm:hover { background: #f3f4f6; }
.btn-sm.warn { color: #D97706; border-color: #FCD34D; }
.btn-sm.warn:hover { background: #FFFBEB; }
.btn-sm.danger { color: #DC2626; border-color: #FCA5A5; }
.btn-sm.danger:hover { background: #FEF2F2; }

.empty { text-align: center; padding: 4rem; color: #999; font-size: 1.25rem; }

.stats { display: grid; grid-template-columns: repeat(auto-fill, minmax(180px, 1fr)); gap: 1rem; }
.stat-card { background: #fff; padding: 1.5rem; border-radius: 8px; text-align: center; box-shadow: 0 1px 3px rgba(0,0,0,0.06); }
.stat-num { font-size: 2rem; font-weight: 700; color: #FF6B00; }
.stat-label { margin-top: 0.5rem; color: #6b7280; font-size: 0.875rem; }
</style>
