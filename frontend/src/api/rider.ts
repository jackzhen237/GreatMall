import api from './index'

export function registerRider(data: any) { return api.post('/rider/register', data) }
export function getRiderDetail(riderId: string) { return api.get(`/rider/detail/${riderId}`) }
export function updateRider(data: any) { return api.post('/rider/update', data) }
export function updateRiderLocation(riderId: string, lat: number, lng: number) { return api.post('/rider/updateLocation', null, { params: { riderId, lat, lng } }) }
export function queryNearbyIdleRiders(lat: number, lng: number, radius?: number) { return api.get('/rider/queryNearbyIdleRiders', { params: { lat, lng, radius } }) }
export function updateRiderStatus(riderId: string, isIdle: boolean) { return api.post('/rider/updateStatus', null, { params: { riderId, isIdle } }) }
export function updateOrderCount(riderId: string, count: number) { return api.post('/rider/updateOrderCount', null, { params: { riderId, count } }) }
export function completeOrder(riderId: string, minutes: number) { return api.post('/rider/completeOrder', null, { params: { riderId, deliveryMinutes: minutes } }) }
export function completeDelivery(orderId: number, riderId: string, deliveryMinutes?: number) { return api.post('/rider/completeDelivery', null, { params: { orderId, riderId, deliveryMinutes: deliveryMinutes || 25 } }) }
export function joinPool(riderId: string) { return api.get('/rider/joinPool', { params: { riderId } }) }
export function leavePool(riderId: string) { return api.get('/rider/leavePool', { params: { riderId } }) }
export function heartbeat(riderId: string) { return api.get('/rider/heartbeat', { params: { riderId } }) }
