<script setup lang="ts">
const currentYear = new Date().getFullYear()

const footerLinks = [
  { title: '服务支持', links: ['帮助中心', '配送说明', '退换货政策', '常见问题'] },
  { title: '关于我们', links: ['公司介绍', '加入我们', '联系我们', '媒体报道'] },
  { title: '商家入驻', links: ['入驻流程', '资质要求', '合作咨询', '培训支持'] }
]
</script>

<template>
  <footer class="footer">
    <div class="footer-container">
      <div class="footer-content">
        <div class="footer-section brand-section">
          <div class="brand-info">
            <span class="brand-icon">🛒</span>
            <span class="brand-text">即时零售</span>
          </div>
          <p class="brand-description">
            即时零售，让购物更快捷、更便利。30分钟极速配送，新鲜到家。
          </p>
          <div class="social-links">
            <span class="social-icon">📱</span>
            <span class="social-icon">💬</span>
            <span class="social-icon">📧</span>
          </div>
        </div>
        
        <div v-for="section in footerLinks" :key="section.title" class="footer-section">
          <h4 class="section-title">{{ section.title }}</h4>
          <ul class="section-links">
            <li v-for="link in section.links" :key="link">
              <button class="footer-link">{{ link }}</button>
            </li>
          </ul>
        </div>
        
        <div class="footer-section contact-section">
          <h4 class="section-title">联系我们</h4>
          <div class="contact-info">
            <p class="contact-item">📞 客服热线：400-888-8888</p>
            <p class="contact-item">🕐 服务时间：7:00-23:00</p>
            <p class="contact-item">📍 总部地址：北京市朝阳区科技园区</p>
          </div>
        </div>
      </div>
      
      <div class="footer-bottom">
        <p class="copyright">© {{ currentYear }} 即时零售. All rights reserved.</p>
        <div class="legal-links">
          <button class="legal-link">隐私政策</button>
          <button class="legal-link">用户协议</button>
          <button class="legal-link">营业执照</button>
        </div>
      </div>
    </div>
  </footer>
</template>

<style scoped>
.footer {
  background: var(--color-foreground);
  color: white;
  padding: 2rem 0;
  margin-top: auto;
}

.footer-container {
  max-width: 1280px;
  margin: 0 auto;
  padding: 0 1rem;
}

.footer-content {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(250px, 1fr));
  gap: 2rem;
  margin-bottom: 2rem;
}

.footer-section {
  padding: 1rem;
}

.brand-section {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.brand-info {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.brand-icon {
  font-size: 1.5rem;
}

.brand-text {
  font-family: var(--font-heading);
  font-size: 1.25rem;
  font-weight: 700;
}

.brand-description {
  font-size: 0.875rem;
  line-height: 1.6;
  opacity: 0.8;
  margin: 0;
}

.social-links {
  display: flex;
  gap: 1rem;
}

.social-icon {
  width: 36px;
  height: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(255, 255, 255, 0.1);
  border-radius: 50%;
  font-size: 1rem;
  cursor: pointer;
  transition: all var(--transition-fast);
  
  &:hover {
    background: rgba(255, 255, 255, 0.2);
    transform: translateY(-2px);
  }
}

.section-title {
  font-family: var(--font-heading);
  font-size: 1rem;
  font-weight: 600;
  margin-bottom: 1rem;
}

.section-links {
  list-style: none;
  padding: 0;
  margin: 0;
}

.footer-link {
  display: block;
  padding: 0.5rem 0;
  background: none;
  border: none;
  color: rgba(255, 255, 255, 0.8);
  font-size: 0.875rem;
  text-align: left;
  transition: color var(--transition-fast);
  
  &:hover {
    color: var(--color-accent);
  }
}

.contact-info {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.contact-item {
  font-size: 0.875rem;
  opacity: 0.8;
  margin: 0;
}

.footer-bottom {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 1rem;
  padding-top: 2rem;
  border-top: 1px solid rgba(255, 255, 255, 0.1);
}

.copyright {
  font-size: 0.875rem;
  opacity: 0.6;
  margin: 0;
}

.legal-links {
  display: flex;
  gap: 1.5rem;
}

.legal-link {
  background: none;
  border: none;
  color: rgba(255, 255, 255, 0.6);
  font-size: 0.875rem;
  transition: color var(--transition-fast);
  
  &:hover {
    color: white;
  }
}

@media (min-width: 768px) {
  .footer-bottom {
    flex-direction: row;
    justify-content: space-between;
  }
}
</style>