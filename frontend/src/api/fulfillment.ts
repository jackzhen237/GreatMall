import api from './index'

export function assignRider(param: any) { return api.post('/fulfillment/assignRider', param) }
export function updateDeliveryStatus(orderId: number, status: number) { return api.post('/fulfillment/updateDeliveryStatus', null, { params: { orderId, deliveryStatus: status } }) }
export function queryIdleRiders(lat: number, lng: number, radius?: number) { return api.get('/fulfillment/queryIdleRiders', { params: { lat, lng, radius } }) }
export function smartDispatch(param: any) { return api.post('/fulfillment/smartDispatch', param) }
export function reportException(param: any) { return api.post('/fulfillment/reportException', param) }
export function calculateDistance(lat1: number, lng1: number, lat2: number, lng2: number) { return api.get('/fulfillment/calculateDistance', { params: { lat1, lng1, lat2, lng2 } }) }
export function queryNearbyStores(lat: number, lng: number, radius?: number) { return api.get('/fulfillment/queryNearbyStores', { params: { lat, lng, radius } }) }
export function storeListAll() { return api.get('/store/listAll') }
export function getOrderMessage(orderId: number) { return api.get(`/fulfillment/orderMessage/${orderId}`) }
