<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { getCouponList, getMyCoupons, claimCoupon } from '@/api/coupon'
import { ElMessage } from 'element-plus'

const coupons = ref<any[]>([])
const myCoupons = ref<any[]>([])
const activeTab = ref('all')

onMounted(() => { fetchAll(); fetchMy() })

async function fetchAll() { try { const r: any = await getCouponList(); coupons.value = r || [] } catch { } }
async function fetchMy() { try { const r: any = await getMyCoupons(); myCoupons.value = r || [] } catch { } }

async function handleClaim(id: number) {
  try { await claimCoupon(id); ElMessage.success('领取成功'); fetchMy() } catch { }
}
</script>

<template>
  <div class="coupon-page">
    <h2>领券中心</h2>
    <el-tabs v-model="activeTab">
      <el-tab-pane label="全部优惠券" name="all" />
      <el-tab-pane label="我的优惠券" name="my" />
    </el-tabs>

    <div v-if="activeTab === 'all'">
      <div v-if="!coupons.length" class="empty">暂无可用优惠券</div>
      <div v-else class="coupon-grid">
        <div v-for="c in coupons" :key="c.id" class="coupon-card">
          <div class="coupon-amount">&yen;{{ c.amount || c.couponAmount }}</div>
          <div class="coupon-info">
            <div class="coupon-name">{{ c.name || '优惠券' }}</div>
            <div class="coupon-min" v-if="c.minPoint">满 &yen;{{ c.minPoint }} 可用</div>
            <div class="coupon-date">{{ c.startTime || '' }} ~ {{ c.endTime || '' }}</div>
          </div>
          <button class="btn-claim" @click="handleClaim(c.id)">领取</button>
        </div>
      </div>
    </div>

    <div v-if="activeTab === 'my'">
      <div v-if="!myCoupons.length" class="empty">暂无优惠券</div>
      <div v-else class="coupon-grid">
        <div v-for="c in myCoupons" :key="c.id" class="coupon-card" :class="{ used: c.useStatus === 1 }">
          <div class="coupon-amount">&yen;{{ c.amount || c.couponAmount }}</div>
          <div class="coupon-info">
            <div class="coupon-name">{{ c.name || '优惠券' }}</div>
            <div>{{ c.useStatus === 0 ? '未使用' : c.useStatus === 1 ? '已使用' : '已过期' }}</div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.coupon-page { max-width: 900px; margin: 0 auto; padding: 2rem 1.5rem; }
.coupon-page h2 { margin-bottom: 1rem; }
.empty { text-align: center; padding: 3rem; color: #999; }
.coupon-grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 1rem; }
.coupon-card { display: flex; align-items: center; padding: 1rem; background: #fff; border: 1px solid #FF6B00; border-radius: 8px; gap: 1rem; }
.coupon-card.used { opacity: 0.5; border-color: #ccc; }
.coupon-amount { font-size: 1.75rem; font-weight: 700; color: #e60012; min-width: 80px; }
.coupon-info { flex: 1; }
.coupon-name { font-weight: 600; }
.coupon-min, .coupon-date { font-size: 0.75rem; color: #888; }
.btn-claim { padding: 0.5rem 1rem; background: #FF6B00; color: #fff; border: none; border-radius: 6px; cursor: pointer; font-weight: 600; }
</style>
