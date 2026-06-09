<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { useRouter } from 'vue-router'
import { useCartStore } from '@/stores/useCartStore'
import { generateOrder, generateConfirmOrder, generateUuid } from '@/api/order'
import { getAddressList } from '@/api/address'
import { getMyCoupons } from '@/api/coupon'
import { ElMessage } from 'element-plus'

const router = useRouter()
const cartStore = useCartStore()

const addresses = ref<any[]>([])
const coupons = ref<any[]>([])
const selectedAddressId = ref<number | null>(null)
const selectedCouponId = ref<number | null>(null)
const paying = ref(false)
const orderUuid = ref(generateUuid())

// 金额：全部来自后端 generateConfirmOrder
const amountLoading = ref(true)
const amountError = ref('')
const amountData = ref<any>(null)

const totalAmount   = computed(() => amountData.value?.totalAmount ?? 0)
const freightAmount = computed(() => amountData.value?.freightAmount ?? 0)
const promotionAmt  = computed(() => amountData.value?.promotionAmount ?? 0)
const payAmount     = computed(() => amountData.value?.payAmount ?? 0)
const freeShipping  = computed(() => amountData.value?.freeShipping ?? false)
const freeReason    = computed(() => amountData.value?.freeReason ?? '')
const baseFee       = computed(() => amountData.value?.baseFee ?? 0)
const distanceFee   = computed(() => amountData.value?.distanceFee ?? 0)
const weightFee     = computed(() => amountData.value?.weightFee ?? 0)
const weatherMul    = computed(() => amountData.value?.weatherMultiplier ?? 1)
const timeMul       = computed(() => amountData.value?.timeMultiplier ?? 1)

async function loadAmount() {
  amountLoading.value = true
  amountError.value = ''
  try {
    const ids = [...cartStore.selectedIds]
    if (!ids.length) {
      amountError.value = '未选择商品，请返回购物车勾选'
      return
    }
    const res: any = await generateConfirmOrder(ids, selectedCouponId.value, selectedAddressId.value)
    const calc = res?.calcAmount
    if (!calc || calc.payAmount == null) {
      amountError.value = '获取金额失败'
      return
    }
    amountData.value = calc
  } catch (e: any) {
    amountError.value = e?.message || '获取金额失败'
  } finally {
    amountLoading.value = false
  }
}

onMounted(async () => {
  // 1. 确保购物车数据已加载
  await cartStore.fetchCart()
  if (!cartStore.selectedIds.size) {
    ElMessage.warning('未选择商品，请先勾选购物车中的商品')
    router.replace('/cart')
    return
  }
  // 2. 并行加载地址、优惠券、金额
  try { const r: any = await getAddressList(); addresses.value = r || [] } catch {}
  try { const r: any = await getMyCoupons(0); coupons.value = r || [] } catch {}
  await loadAmount()
})

function onAddressClick(id: number) {
  selectedAddressId.value = id
  loadAmount()
}

function onCouponChange() {
  loadAmount()
}

async function submitOrder() {
  if (!selectedAddressId.value) { ElMessage.warning('请选择收货地址'); return }
  paying.value = true
  try {
    const result: any = await generateOrder({
      cartIds: [...cartStore.selectedIds],
      couponId: selectedCouponId.value,
      memberReceiveAddressId: selectedAddressId.value,
      payType: 1,
      useIntegration: 0,
      orderUuid: orderUuid.value,
    })
    const sn = result?.orderSn
    const pay = result?.payAmount
    if (!sn) { ElMessage.error('订单创建失败'); return }
    ElMessage.success('订单创建成功，跳转支付')
    location.href = `/alipay/webPay?outTradeNo=${sn}&subject=${encodeURIComponent(result?.subject || '商城订单')}&totalAmount=${pay}`
  } catch (e: any) {
    ElMessage.error(e?.message || '下单失败')
    paying.value = false
  }
}
</script>

<template>
  <div class="chk">
    <h2>确认订单</h2>

    <!-- 地址 -->
    <section>
      <h3>收货地址</h3>
      <div v-if="!addresses.length" class="tip">暂无地址</div>
      <div v-else class="addrs">
        <div v-for="a in addresses" :key="a.id"
             class="card" :class="{ sel: selectedAddressId === a.id }"
             @click="onAddressClick(a.id)">
          <strong>{{ a.name }} {{ a.phoneNumber }}</strong>
          <div>{{ a.province }}{{ a.city }}{{ a.region }} {{ a.detailAddress }}</div>
          <span v-if="a.defaultStatus===1" class="tag">默认</span>
        </div>
      </div>
    </section>

    <!-- 商品 -->
    <section>
      <h3>商品清单</h3>
      <div v-for="it in cartStore.selectedItems" :key="it.id" class="item">
        <img :src="it.productPic||'https://picsum.photos/60/60'" />
        <span class="nm">{{ it.productName }}</span>
        <span>x{{ it.quantity }}</span>
        <strong>&yen;{{ (it.price * it.quantity).toFixed(2) }}</strong>
      </div>
    </section>

    <!-- 优惠券 -->
    <section v-if="coupons.length">
      <h3>优惠券</h3>
      <select v-model="selectedCouponId" @change="onCouponChange" class="sel">
        <option :value="null">不使用</option>
        <option v-for="c in coupons" :key="c.id" :value="c.id">
          {{ c.name||c.couponType }} - &yen;{{ c.amount||c.couponAmount }}
        </option>
      </select>
    </section>

    <!-- 金额 -->
    <div class="bar">
      <!-- loading -->
      <div v-if="amountLoading" class="rows" style="color:#ccc">计算金额中...</div>

      <!-- error -->
      <div v-else-if="amountError" class="rows">
        <span style="color:#e60012">{{ amountError }}</span>
        <button class="retry" @click="loadAmount">重试</button>
      </div>

      <!-- data -->
      <div v-else class="rows">
        <div class="r"><span>商品合计</span><span>&yen;{{ totalAmount.toFixed(2) }}</span></div>
        <div v-if="promotionAmt > 0" class="r off"><span>促销优惠</span><span>-&yen;{{ promotionAmt.toFixed(2) }}</span></div>
        <div class="r"><span>配送费</span>
          <span v-if="freeShipping" class="free">{{ freeReason }}</span>
          <span v-else>&yen;{{ freightAmount.toFixed(2) }}</span>
        </div>
        <div v-if="!freeShipping && baseFee" class="detail">
          <small>基础 ¥{{ baseFee.toFixed(2) }} + 距离 ¥{{ distanceFee.toFixed(2) }} + 重量 ¥{{ weightFee.toFixed(2) }}</small>
          <small v-if="weatherMul!==1"> × 天气 {{ weatherMul }}</small>
          <small v-if="timeMul!==1"> × 时段 {{ timeMul }}</small>
        </div>
        <div class="r total"><span>应付</span><span>&yen;{{ payAmount.toFixed(2) }}</span></div>
      </div>

      <button class="btn" :disabled="paying||amountLoading" @click="submitOrder">
        {{ paying?'提交中...':'提交订单' }}
      </button>
    </div>
  </div>
</template>

<style scoped>
.chk{max-width:760px;margin:0 auto;padding:24px}
h2{margin-bottom:16px}
h3{font-size:15px;font-weight:600;margin-bottom:10px}
section{margin-bottom:20px}
.tip{color:#999;font-size:13px}
.addrs{display:grid;grid-template-columns:1fr 1fr;gap:10px}
.card{padding:12px;border:2px solid #eee;border-radius:8px;cursor:pointer;position:relative}
.card.sel{border-color:#ff6b00;background:#fff8f2}
.tag{position:absolute;top:8px;right:8px;background:#ff6b00;color:#fff;font-size:11px;padding:2px 8px;border-radius:4px}
.item{display:flex;align-items:center;gap:10px;padding:8px 0;border-bottom:1px solid #f5f5f5}
.item img{width:48px;height:48px;border-radius:6px;object-fit:cover}
.nm{flex:1}
.sel{width:100%;padding:8px;border:1px solid #ddd;border-radius:6px}
.bar{position:sticky;bottom:16px;background:#fff;border:1px solid #eee;border-radius:8px;padding:14px;display:flex;justify-content:space-between;align-items:flex-start}
.rows{display:flex;flex-direction:column;gap:4px}
.r{display:flex;justify-content:space-between;gap:24px}
.r.total{font-size:18px;font-weight:700;color:#e60012;margin-top:6px;padding-top:6px;border-top:1px dashed #ddd}
.r.off span:last-child{color:#e60012}
.free{color:#07c160;font-weight:600}
.detail{color:#999;font-size:11px;display:flex;gap:8px;flex-wrap:wrap}
.btn{padding:12px 36px;background:#ff6b00;color:#fff;border:none;border-radius:8px;font-size:15px;font-weight:600;cursor:pointer}
.btn:disabled{background:#ccc}
.retry{border:none;background:none;color:#ff6b00;cursor:pointer;font-size:13px;padding:0}
</style>
