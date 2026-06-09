import api from './index'

export function getCartList() { return api.get('/cart/list') }
export function addToCart(item: any) { return api.post('/cart/add', item) }
export function updateCartQuantity(id: number, quantity: number) { return api.get('/cart/update/quantity', { params: { id, quantity } }) }
export function deleteCartItems(ids: number[]) { return api.post('/cart/delete', ids) }
export function clearCart() { return api.post('/cart/clear') }
export function getCartPromotion(cartIds: number[]) { return api.get('/cart/list/promotion', { params: { 'cartIds': cartIds.join(',') } }) }
