import api from './index'

export function getCouponList(params?: any) { return api.get('/coupon/list', { params }) }
export function getMyCoupons(status?: number) { return api.get('/member/coupon/list', { params: { useStatus: status } }) }
export function claimCoupon(couponId: number) { return api.post(`/member/coupon/add/${couponId}`) }
export function getCartCoupons() { return api.get('/member/coupon/list/cart/0') }
