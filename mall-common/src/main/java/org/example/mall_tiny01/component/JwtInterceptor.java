package org.example.mall_tiny01.component;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.SignatureException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.mall_tiny01.config.JwtConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.servlet.HandlerInterceptor;
// 注意：这里不放 @Component，改为在 WebConfig 中 @Bean 创建，
// 避免 Spring 自动注册一个不带排除规则的拦截器副本
public class JwtInterceptor implements HandlerInterceptor {
    @Autowired
    private JwtConfig jwtConfig;

    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String uri = request.getRequestURI();
        String method = request.getMethod();
        
        if (method.equals("OPTIONS")) {
            return true;
        }
        
        if (uri.equals("/") || uri.contains("/admin/login") || uri.contains("/login")) {
            return true;
        }

        // 放行支付宝支付页面（浏览器整页跳转，不带 token header）
        if (uri.contains("/alipay")) {
            return true;
        }

        // 放行 WebSocket（骑手端连接，通过 riderId 参数识别）
        if (uri.contains("/ws/")) {
            return true;
        }

        // 放行 Swagger / Actuator / 静态资源
        if (uri.contains("/swagger-ui") || uri.contains("/v3/api-docs")
                || uri.contains("/swagger-resources") || uri.contains("/webjars")
                || uri.contains("/actuator") || uri.endsWith(".html")) {
            return true;
        }
        
        String token = request.getHeader("token");
        if (token == null || token.isEmpty()) {
            token = request.getHeader("Authorization");
        }

        if (token == null || token.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":401,\"message\":\"未登录\"}");
            return false;
        }

        if (token.startsWith("Bearer ")) {
            token = token.substring(7);
        }

        try {
            Jwts.parser()
                    .setSigningKey(jwtConfig.secret)
                    .parseClaimsJws(token);
            
            String username = jwtConfig.getUserName(token);
            UserContext.setUsername(username);
            
            return true;
        } catch (Exception e) {
            System.out.println("JWT验证失败，token: " + token);
            System.out.println("错误信息: " + e.getClass().getName() + " - " + e.getMessage());
            e.printStackTrace();
            response.setStatus(401);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":401,\"message\":\"登陆验证失败: " + e.getMessage() + "\"}");
            return false;
        }
    }
    
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        UserContext.clear();
    }
}
