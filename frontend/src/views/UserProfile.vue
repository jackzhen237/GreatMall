<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { getAddressList, addAddress, updateAddress, deleteAddress } from '@/api/address'
import { getMyCoupons } from '@/api/coupon'
import { getMemberInfo } from '@/api/auth'
import { ElMessage, ElMessageBox } from 'element-plus'

const userInfo = ref<any>(null)
const addresses = ref<any[]>([])
const coupons = ref<any[]>([])
const activeTab = ref('address')
const showAddrDialog = ref(false)
const editingAddr = ref<any>(null)
const addrForm = ref({ name: '', phoneNumber: '', province: '', city: '', region: '', detailAddress: '' })

onMounted(async () => {
  try { userInfo.value = await getMemberInfo() } catch { }
  try { const r: any = await getAddressList(); addresses.value = r || [] } catch { }
  try { const r: any = await getMyCoupons(); coupons.value = r || [] } catch { }
})

function openAddrDialog(addr?: any) {
  editingAddr.value = addr || null
  addrForm.value = addr ? { ...addr } : { name: '', phoneNumber: '', province: '', city: '', region: '', detailAddress: '' }
  showAddrDialog.value = true
}

async function saveAddr() {
  if (editingAddr.value?.id) {
    await updateAddress(editingAddr.value.id, addrForm.value)
  } else {
    await addAddress(addrForm.value)
  }
  showAddrDialog.value = false
  ElMessage.success('保存成功')
  const r: any = await getAddressList(); addresses.value = r || []
}

async function delAddr(id: number) {
  try { await ElMessageBox.confirm('确认删除？') } catch { return }
  await deleteAddress(id)
  ElMessage.success('已删除')
  const r: any = await getAddressList(); addresses.value = r || []
}
</script>

<template>
  <div class="profile-page">
    <h2>个人中心</h2>
    <div class="user-card" v-if="userInfo">
      <div class="avatar">{{ (userInfo.nickname || userInfo.username || '?')[0] }}</div>
      <div>
        <div class="uname">{{ userInfo.nickname || userInfo.username }}</div>
        <div class="uphone">{{ userInfo.phone }}</div>
      </div>
    </div>

    <el-tabs v-model="activeTab">
      <el-tab-pane label="收货地址" name="address" />
      <el-tab-pane label="我的优惠券" name="coupons" />
    </el-tabs>

    <div v-if="activeTab === 'address'">
      <button class="btn-add" @click="openAddrDialog()">+ 新增地址</button>
      <div v-if="!addresses.length" class="empty">暂无地址</div>
      <div v-for="addr in addresses" :key="addr.id" class="addr-card">
        <div class="addr-contact">{{ addr.name }} {{ addr.phoneNumber }}</div>
        <div class="addr-detail">{{ addr.province }}{{ addr.city }}{{ addr.region }} {{ addr.detailAddress }}</div>
        <div class="addr-actions">
          <button @click="openAddrDialog(addr)">编辑</button>
          <button @click="delAddr(addr.id)" class="btn-del">删除</button>
        </div>
      </div>
    </div>

    <div v-if="activeTab === 'coupons'">
      <div v-if="!coupons.length" class="empty">暂无优惠券</div>
      <div v-else class="coupon-list">
        <div v-for="c in coupons" :key="c.id" class="coupon-item">
          <span>&yen;{{ c.amount || c.couponAmount }}</span>
          <span>{{ c.name }}</span>
          <span :class="{ used: c.useStatus === 1 }">{{ c.useStatus === 0 ? '未使用' : '已使用' }}</span>
        </div>
      </div>
    </div>

    <div v-if="showAddrDialog" class="dialog-overlay" @click.self="showAddrDialog = false">
      <div class="dialog-box">
        <h3>{{ editingAddr?.id ? '编辑地址' : '新增地址' }}</h3>
        <div class="form-item"><label>收货人</label><input v-model="addrForm.name" /></div>
        <div class="form-item"><label>手机号</label><input v-model="addrForm.phoneNumber" /></div>
        <div class="form-row">
          <div class="form-item"><label>省</label><input v-model="addrForm.province" /></div>
          <div class="form-item"><label>市</label><input v-model="addrForm.city" /></div>
          <div class="form-item"><label>区</label><input v-model="addrForm.region" /></div>
        </div>
        <div class="form-item"><label>详细地址</label><input v-model="addrForm.detailAddress" /></div>
        <div class="dialog-actions">
          <button @click="showAddrDialog = false">取消</button>
          <button class="btn-primary" @click="saveAddr">保存</button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.profile-page { max-width: 700px; margin: 0 auto; padding: 2rem 1.5rem; }
.profile-page h2 { margin-bottom: 1rem; }
.user-card { display: flex; align-items: center; gap: 1rem; padding: 1rem; background: #fff; border: 1px solid #eee; border-radius: 8px; margin-bottom: 1.5rem; }
.avatar { width: 48px; height: 48px; border-radius: 50%; background: #FF6B00; color: #fff; display: flex; align-items: center; justify-content: center; font-size: 1.25rem; font-weight: 600; }
.uname { font-weight: 600; } .uphone { font-size: 0.8125rem; color: #888; }
.empty { text-align: center; padding: 2rem; color: #999; }
.btn-add { padding: 0.5rem 1rem; background: #FF6B00; color: #fff; border: none; border-radius: 6px; cursor: pointer; margin-bottom: 0.75rem; }
.addr-card { padding: 0.75rem; border: 1px solid #eee; border-radius: 8px; margin-bottom: 0.5rem; }
.addr-contact { font-weight: 600; margin-bottom: 0.25rem; }
.addr-detail { font-size: 0.875rem; color: #666; }
.addr-actions { display: flex; gap: 0.5rem; margin-top: 0.5rem; }
.addr-actions button { padding: 0.25rem 0.75rem; border: 1px solid #ddd; background: #fff; border-radius: 4px; cursor: pointer; font-size: 0.8125rem; }
.btn-del { color: #e60012 !important; }
.coupon-item { display: flex; gap: 1.5rem; padding: 0.5rem 0; border-bottom: 1px solid #f5f5f5; }
.used { color: #999; }
.dialog-overlay { position: fixed; inset: 0; background: rgba(0,0,0,0.4); display: flex; align-items: center; justify-content: center; z-index: 1000; }
.dialog-box { background: #fff; border-radius: 12px; padding: 2rem; width: 460px; max-height: 90vh; overflow-y: auto; }
.dialog-box h3 { margin-bottom: 1rem; }
.form-item { margin-bottom: 0.75rem; }
.form-item label { display: block; font-size: 0.8125rem; margin-bottom: 0.25rem; }
.form-item input { width: 100%; padding: 0.5rem; border: 1px solid #ddd; border-radius: 6px; box-sizing: border-box; }
.form-row { display: flex; gap: 0.5rem; }
.form-row .form-item { flex: 1; }
.dialog-actions { display: flex; justify-content: flex-end; gap: 0.75rem; margin-top: 1rem; }
.dialog-actions button { padding: 0.5rem 1.25rem; border: 1px solid #ddd; background: #fff; border-radius: 6px; cursor: pointer; }
.dialog-actions .btn-primary { background: #FF6B00; color: #fff; border-color: #FF6B00; }
</style>
