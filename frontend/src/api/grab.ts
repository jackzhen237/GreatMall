import api from './index'

export function getGrabableOrders(limit?: number) {
  return api.get('/fulfillment/grabableOrders', { params: { limit: limit || 20 } })
}

export function grabOrder(orderId: number, riderId: string) {
  return api.post(`/fulfillment/grab/${orderId}`, null, { params: { riderId } })
}

export function acceptOrder(orderId: number, riderId: string) {
  return api.post(`/fulfillment/accept/${orderId}`, null, { params: { riderId } })
}

export function rejectOrder(orderId: number, riderId: string) {
  return api.post(`/fulfillment/reject/${orderId}`, null, { params: { riderId } })
}

export function getDispatchContext(orderId: number) {
  return api.get(`/fulfillment/dispatch/context/${orderId}`)
}

export function getRiderOrders(riderId: string, status?: number) {
  return api.get(`/fulfillment/riderOrders/${riderId}`, { params: { status } })
}

export function getDispatchNotification(orderId: number, riderName: string, distance?: number, address?: string) {
  return api.post('/api/agent/dispatch/notification', { orderId, riderName, distance, address })
}
