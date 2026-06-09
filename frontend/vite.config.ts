import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { resolve } from 'path'

// 页面导航（Accept: text/html）不代理，交给 Vue Router SPA fallback
const bypassSPA = (req: any) => {
  const accept = req.headers?.accept || ''
  if (accept.includes('text/html')) return '/index.html'
}

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': resolve(__dirname, 'src')
    }
  },
  server: {
    port: 3000,
    proxy: {
      '/api/agent': {
        target: 'http://localhost:8088',
        changeOrigin: true
      },
      '/api': {
        target: 'http://localhost:8090',
        changeOrigin: true
      },
      '/sso': {
        target: 'http://localhost:8090',
        changeOrigin: true
      },
      '/product': {
        target: 'http://localhost:8090',
        changeOrigin: true,
        bypass: bypassSPA,
      },
      '/brand': {
        target: 'http://localhost:8090',
        changeOrigin: true,
        bypass: bypassSPA,
      },
      '/sku': {
        target: 'http://localhost:8090',
        changeOrigin: true,
      },
      '/order': {
        target: 'http://localhost:8082',
        changeOrigin: true,
        bypass: bypassSPA,
      },
      '/cart': {
        target: 'http://localhost:8090',
        changeOrigin: true,
        bypass: bypassSPA,
      },
      '/member': {
        target: 'http://localhost:8090',
        changeOrigin: true,
        bypass: bypassSPA,
      },
      '/coupon': {
        target: 'http://localhost:8090',
        changeOrigin: true,
        bypass: bypassSPA,
      },
      '/admin/': {
        target: 'http://localhost:8090',
        changeOrigin: true,
        bypass: bypassSPA,
      },
      '^/rider/(joinPool|leavePool|heartbeat|updateLocation|detail|grabOrders|grab|deliver|completeDelivery|list)': {
        target: 'http://localhost:8090',
        changeOrigin: true,
      },
      '/fulfillment': {
        target: 'http://localhost:8090',
        changeOrigin: true,
      },
      '/store': {
        target: 'http://localhost:8090',
        changeOrigin: true,
      },
      '/home': {
        target: 'http://localhost:8090',
        changeOrigin: true,
        bypass: bypassSPA,
      },
      '/companyAddress': {
        target: 'http://localhost:8090',
        changeOrigin: true,
      },
      '/productCategory': {
        target: 'http://localhost:8090',
        changeOrigin: true,
      },
      '/productAttribute': {
        target: 'http://localhost:8090',
        changeOrigin: true,
      },
      '/alipay': {
        target: 'http://localhost:8090',
        changeOrigin: true
      },
      '/subject': {
        target: 'http://localhost:8090',
        changeOrigin: true,
        bypass: bypassSPA,
      },
      '/prefrenceArea': {
        target: 'http://localhost:8090',
        changeOrigin: true,
      }
    }
  }
})
