package org.example.mallai.rag;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import org.example.mall_tiny01.mbg.model.PmsProduct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 商品向量同步服务
 *
 * 负责在商品 CRUD 时同步更新：
 * 1. pgvector 向量库（语义检索）
 * 2. PostgreSQL FTS 索引（精准检索）
 *
 * 当 PMS 中商品新增/修改/删除时，调用对应方法同步。
 */
@Service
public class ProductVectorSyncService {

    private static final Logger logger = LoggerFactory.getLogger(ProductVectorSyncService.class);
    private static final int CHUNK_SIZE = 200;
    private static final int CHUNK_OVERLAP = 50;

    private final JdbcTemplate jdbc;
    private final EmbeddingModel embeddingModel;

    public ProductVectorSyncService(@Qualifier("pgJdbcTemplate") JdbcTemplate jdbc,
                                     EmbeddingModel embeddingModel) {
        this.jdbc = jdbc;
        this.embeddingModel = embeddingModel;
    }

    /** 新增或更新单个商品到向量库 */
    public void syncProduct(PmsProduct product) {
        Long productId = product.getId();
        // 先删旧数据
        deleteProduct(productId);
        // 写入新数据
        Document doc = MallDocument.createProductDocument(product);
        insertProductDoc(doc);
        logger.info("商品 {} 同步完成: {}", productId, product.getName());
    }

    /** 从向量库删除商品 */
    public void deleteProduct(Long productId) {
        jdbc.update("DELETE FROM mall_product_chunks WHERE product_id = ?", productId);
        jdbc.update("DELETE FROM mall_product_catalog WHERE product_id = ?", productId);
    }

    /** 批量同步 */
    public void syncAll(List<PmsProduct> products) {
        jdbc.execute("DELETE FROM mall_product_chunks");
        jdbc.execute("DELETE FROM mall_product_catalog");
        for (PmsProduct p : products) {
            try {
                insertProductDoc(MallDocument.createProductDocument(p));
            } catch (Exception e) {
                logger.error("商品 {} 同步失败: {}", p.getId(), e.getMessage());
            }
        }
        logger.info("批量同步完成，共 {} 个商品", products.size());
    }

    private void insertProductDoc(Document doc) {
        String productId = doc.metadata().getString("productId");
        String productName = doc.metadata().getString("productName");
        String brandName = doc.metadata().getString("brandName");
        String categoryName = doc.metadata().getString("categoryName");
        String price = doc.metadata().getString("price");
        String originalPrice = doc.metadata().getString("originalPrice");
        String promotionPrice = doc.metadata().getString("promotionPrice");
        String subTitle = doc.metadata().getString("subTitle");
        String keywords = doc.metadata().getString("keywords");
        String description = doc.metadata().getString("description");
        String stock = doc.metadata().getString("stock");
        String sale = doc.metadata().getString("sale");
        String fullText = doc.text();

        // 插入父表并直接返回 id
        Long parentId = jdbc.queryForObject("""
            INSERT INTO mall_product_catalog
                (product_id, product_name, brand_name, category_name, price, original_price,
                 promotion_price, sub_title, keywords, description, attributes, stock, sale, full_text)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            RETURNING id
        """, Long.class,
             Long.parseLong(productId), productName, brandName, categoryName, price,
             originalPrice, promotionPrice, subTitle, keywords, keywords, description,
             stock != null ? Integer.parseInt(stock) : 0,
             sale != null ? Integer.parseInt(sale) : 0,
             fullText);

        // 重叠分片 + 向量化
        List<String> chunks = splitChunks(fullText);
        for (int i = 0; i < chunks.size(); i++) {
            String chunkText = chunks.get(i);
            TextSegment segment = TextSegment.from(chunkText);
            Embedding embedding = embeddingModel.embed(segment).content();
            String vectorStr = embedding.vectorAsList().stream()
                    .map(String::valueOf)
                    .collect(Collectors.joining(",", "[", "]"));

            jdbc.update("""
                INSERT INTO mall_product_chunks (parent_id, product_id, chunk_index, chunk_text, embedding, metadata)
                VALUES (?, ?, ?, ?, ?::vector, ?::jsonb)
            """, parentId, Long.parseLong(productId), i, chunkText, vectorStr,
                String.format("{\"product_id\": %s, \"brand_name\": \"%s\", \"category_name\": \"%s\"}",
                    productId, nvl(brandName), nvl(categoryName)));
        }
    }

    private List<String> splitChunks(String text) {
        List<String> chunks = new java.util.ArrayList<>();
        if (text == null || text.isEmpty()) {
            chunks.add("无详细描述");
            return chunks;
        }
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + CHUNK_SIZE, text.length());
            if (end < text.length()) {
                int bp = text.lastIndexOf('。', end);
                if (bp > start && bp > end - 50) end = bp + 1;
                else {
                    bp = text.lastIndexOf('\n', end);
                    if (bp > start && bp > end - 50) end = bp + 1;
                }
            }
            chunks.add(text.substring(start, end).trim());
            // 已处理完所有文本，终止循环（避免 start=end-OVERLAP 永远达不到 text.length() 的死循环）
            if (end >= text.length()) break;
            start = end - CHUNK_OVERLAP;
            if (start < 0) start = 0;
        }
        return chunks;
    }

    private static String nvl(String s) {
        return s == null || s.isEmpty() ? "" : s.replace("\"", "\\\"");
    }
}
