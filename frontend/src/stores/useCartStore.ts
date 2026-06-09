import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { ElMessage } from 'element-plus'

interface CartItem {
  id: number
  productId: number
  productSkuId?: number
  productName: string
  productPic?: string
  price: number
  quantity: number
}

export const useCartStore = defineStore('cart', () => {
  const items = ref<CartItem[]>([])
  const selectedIds = ref<Set<number>>(new Set())
  const loading = ref(false)

  const selectedItems = computed(() => items.value.filter(i => i.id && selectedIds.value.has(i.id)))
  const totalPrice = computed(() => selectedItems.value.reduce((s, i) => s + i.price * i.quantity, 0))
  const selectedCount = computed(() => selectedItems.value.reduce((s, i) => s + i.quantity, 0))

  async function fetchCart() {
    loading.value = true
    try {
      const { default: api } = await import('@/api/index')
      const res: any = await api.get('/cart/list')
      items.value = Array.isArray(res) ? res : []
    } catch (e: any) {
      items.value = []
      if (e?.response?.status !== 401) {
        console.error('获取购物车失败:', e?.message || e)
      }
    } finally { loading.value = false }
  }

  async function addToCart(item: CartItem) {
    const { default: api } = await import('@/api/index')
    try {
      await api.post('/cart/add', item)
      ElMessage.success('已加入购物车')
      await fetchCart()
    } catch (e: any) {
      ElMessage.error(e?.message || '加入购物车失败')
    }
  }

  async function updateQuantity(id: number, quantity: number) {
    if (quantity < 1) return
    const { default: api } = await import('@/api/index')
    await api.get('/cart/update/quantity', { params: { id, quantity } })
    await fetchCart()
  }

  async function removeItems(ids: number[]) {
    const { default: api } = await import('@/api/index')
    await api.post('/cart/delete', ids)
    ids.forEach(id => selectedIds.value.delete(id))
    await fetchCart()
  }

  async function clearCart() {
    const { default: api } = await import('@/api/index')
    await api.post('/cart/clear')
    items.value = []
    selectedIds.value.clear()
  }

  function toggleSelect(id: number) {
    const s = new Set(selectedIds.value)
    s.has(id) ? s.delete(id) : s.add(id)
    selectedIds.value = s
  }

  function selectAll() {
    selectedIds.value = new Set(items.value.filter(i => i.id).map(i => i.id!))
  }

  function deselectAll() {
    selectedIds.value.clear()
  }

  return { items, selectedIds, loading, selectedItems, totalPrice, selectedCount, fetchCart, addToCart, updateQuantity, removeItems, clearCart, toggleSelect, selectAll, deselectAll }
})
