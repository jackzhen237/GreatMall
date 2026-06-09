import api from './index'

export function generateConfirmOrder(cartIds: number[], couponId?: number | null, addressId?: number | null) {
  return api.post('/order/generateConfirmOrder', { cartIds, couponId, addressId })
}

export function generateOrder(params: any) {
  return api.post('/order/generate', params)
}

export function getOrderList(params: any) {
  return api.get('/order/list', { params })
}

export function getOrderDetail(orderId: number) {
  return api.get(`/order/detail/${orderId}`)
}

export function paySuccess(orderId: number, payType?: number) {
  return api.post('/order/paySuccess', null, { params: { orderId, payType } })
}

export function cancelOrder(orderId: number) {
  return api.post('/order/cancelUserOrder', null, { params: { orderId } })
}

export function confirmReceiveOrder(orderId: number) {
  return api.post('/order/confirmReceiveOrder', null, { params: { orderId } })
}

export function deleteOrder(orderId: number) {
  return api.post('/order/deleteOrder', null, { params: { orderId } })
}

export function getRiderLocation(orderId: number, userLat?: number, userLng?: number) {
  return api.get('/order/track/riderLocation', { params: { orderId, userLat, userLng } })
}

export function reportRiderLocation(orderId: number, lat: number, lng: number) {
  return api.post('/order/track/reportLocation', null, { params: { orderId, lat, lng } })
}

export function generateUuid(): string {
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => {
    const r = (Math.random() * 16) | 0
    const v = c === 'x' ? r : (r & 0x3) | 0x8
    return v.toString(16)
  })
}
