package org.example.mall_tiny01.config;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

import java.util.Date;

/**
 * JWT（JSON Web Token）配置类
 * 
 * JWT是什么？
 * - 一种用于身份认证的令牌（token）
 * - 用户登录成功后，服务器生成一个JWT令牌返回给前端
 * - 前端每次请求都携带这个令牌，服务器验证令牌来判断用户身份
 * 
 * JWT的优点：
 * - 无需在服务器端存储session，减轻服务器压力
 * - 跨服务认证方便（微服务架构）
 * - 令牌自带用户信息，减少数据库查询
 * 
 * JWT的结构：
 * - Header（头部）：算法类型
 * - Payload（载荷）：用户信息（如用户名）
 * - Signature（签名）：防止令牌被篡改
 * 
 * 这个类提供三个核心方法：
 * 1. getToken() - 生成JWT令牌
 * 2. validateToken() - 验证令牌是否有效
 * 3. getUserName() - 从令牌中提取用户名
 */
@Configuration
public class JwtConfig
{
    /**
     * JWT签名密钥（secret）
     * 
     * 这个密钥用于签名和验证JWT令牌，必须保密！
     * - 生成令牌时：用密钥对令牌签名
     * - 验证令牌时：用密钥验证签名是否正确
     * 
     * 为什么密钥要足够长？
     * - HS512算法要求密钥至少64个字符
     * - 密钥太短会导致签名失败
     * - 密钥泄露会导致任何人都能伪造令牌
     */
    public String secret = "sicvnfgoqw135dn67954asef243895hbgropqphfho1312bvc563oqh23kvb3467hk8sb123gknm54kf9abcdef";
    
    /**
     * 生成JWT令牌
     * 
     * 用户登录成功后调用这个方法，生成一个JWT令牌返回给前端。
     * 
     * JWT令牌包含什么？
     * - Subject（主题）：用户名
     * - Expiration（过期时间）：3小时后过期
     * - Signature（签名）：用HS512算法和密钥签名
     * 
     * 前端拿到令牌后怎么用？
     * - 存储在localStorage或cookie中
     * - 每次请求API时，在Header中携带：Authorization: Bearer {token}
     * 
     * @param username 用户名（会存入令牌中）
     * @return 生成的JWT令牌字符串
     */
    public String getToken(String username)
    {
        //生成jwt令牌，secret是yml文件里面的，将username放入令牌中
         return Jwts.builder().setSubject(username)
                 //有效时间为三小时（3小时后令牌过期，用户需要重新登录）
                 .setExpiration(new Date(System.currentTimeMillis() + 1000*60*60*3))
                 //用HS512算法和密钥签名（防止令牌被篡改）
                 .signWith(SignatureAlgorithm.HS512, secret)
                 .compact();  // 生成最终的JWT字符串
    }

    /**
     * 验证JWT令牌是否有效
     * 
     * 每次API请求时，拦截器会调用这个方法验证令牌。
     * 
     * 验证什么？
     * 1. 签名是否正确（用密钥验证）
     * 2. 令牌是否过期（过期会抛异常）
     * 3. 令牌格式是否正确
     * 
     * 如果验证失败会怎样？
     * - 抛出异常，拦截器捕获后返回401错误
     * - 前端收到401错误，跳转到登录页面
     * 
     * @param token JWT令牌字符串
     * @throws Exception 如果令牌无效或过期
     */
    public void validateToken(String token){
         // 用密钥验证令牌的签名和过期时间
         Jwts.parser().setSigningKey(secret).parseClaimsJws(token);
    }

    /**
     * 从JWT令牌中提取用户名
     * 
     * 验证令牌成功后，调用这个方法获取用户名。
     * 
     * 用途：
     * - 根据用户名查询用户信息
     * - 判断用户权限
     * - 记录操作日志
     * 
     * @param token JWT令牌字符串
     * @return 用户名
     */
    public String getUserName(String token){
         // 解析令牌，获取Payload中的Subject（用户名）
         return Jwts.parser().setSigningKey(secret).parseClaimsJws(token).getBody().getSubject();
    }

}
