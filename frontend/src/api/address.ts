import api from './index'

export function getAddressList() { return api.get('/member/address/list') }
export function getAddressDetail(id: number) { return api.get(`/member/address/${id}`) }
export function addAddress(data: any) { return api.post('/member/address/add', data) }
export function updateAddress(id: number, data: any) { return api.post(`/member/address/update/${id}`, data) }
export function deleteAddress(id: number) { return api.post(`/member/address/delete/${id}`) }
