import { createRouter, createWebHistory } from 'vue-router'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      component: () => import('@/components/layout/UserLayout.vue'),
      children: [
        { path: '', name: 'Home', component: () => import('@/views/Home.vue') },
        { path: 'products', name: 'ProductList', component: () => import('@/views/ProductList.vue') },
        { path: 'product/:id', name: 'ProductDetail', component: () => import('@/views/ProductDetail.vue') },
        { path: 'cart', name: 'Cart', component: () => import('@/views/Cart.vue') },
        { path: 'checkout', name: 'Checkout', component: () => import('@/views/Checkout.vue') },
        { path: 'orders', name: 'OrderList', component: () => import('@/views/OrderList.vue') },
        { path: 'order/:id', name: 'OrderDetail', component: () => import('@/views/OrderDetail.vue') },
        { path: 'pay-result', name: 'PayResult', component: () => import('@/views/PayResult.vue') },
        { path: 'tracking/:orderId', name: 'Tracking', component: () => import('@/views/Tracking.vue') },
        { path: 'coupons', name: 'CouponCenter', component: () => import('@/views/CouponCenter.vue') },
        { path: 'profile', name: 'UserProfile', component: () => import('@/views/UserProfile.vue') },
      ]
    },
    {
      path: '/rider',
      component: () => import('@/components/layout/RiderLayout.vue'),
      children: [
        { path: '', name: 'RiderHome', component: () => import('@/views/rider/RiderHome.vue') },
        { path: 'grab', name: 'RiderGrab', component: () => import('@/views/rider/RiderGrab.vue') },
        { path: 'orders', name: 'RiderOrders', component: () => import('@/views/rider/RiderOrders.vue') },
        { path: 'chat/:orderId', name: 'RiderChat', component: () => import('@/views/rider/RiderChat.vue') },
        { path: 'profile', name: 'RiderProfile', component: () => import('@/views/rider/RiderProfile.vue') },
      ]
    },
    { path: '/login', name: 'Login', component: () => import('@/views/Login.vue') },
    { path: '/register', name: 'Register', component: () => import('@/views/Register.vue') },
    { path: '/rider/login', name: 'RiderLogin', component: () => import('@/views/rider/RiderLogin.vue') },
    { path: '/admin', name: 'Admin', component: () => import('@/views/Admin.vue') },
  ]
})

const publicPaths = ['/login', '/register', '/rider/login', '/pay-result']

router.beforeEach((to, _from, next) => {
  const token = localStorage.getItem('token')
  const riderToken = localStorage.getItem('riderToken')
  if (publicPaths.includes(to.path)) return next()
  if (to.path.startsWith('/rider')) {
    if (!riderToken) return next('/rider/login')
    return next()
  }
  if (to.path === '/admin') return next()
  if (!token) return next('/login')
  next()
})

export default router
