package org.example.mallai.rag;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 直接数据导入器（分批处理，防 OOM）
 *
 * 从 MySQL 分页读商品 → Ollama 向量化 → 写入 pgvector。
 * 每批 5 个商品，逐个处理分片，及时释放引用。
 */
@Component
@Order(3)
public class DirectDataImporter implements CommandLineRunner {

    private static final Logger logger = LoggerFactory.getLogger(DirectDataImporter.class);
    private static final int BATCH_SIZE = 5;  // 每批处理 5 个商品（降低内存压力）

    private final JdbcTemplate pgJdbc;
    private final JdbcTemplate mysqlJdbc;
    private final EmbeddingModel embeddingModel;

    public DirectDataImporter(@Qualifier("pgJdbcTemplate") JdbcTemplate pgJdbc,
                               DataSource dataSource,
                               EmbeddingModel embeddingModel) {
        this.pgJdbc = pgJdbc;
        this.mysqlJdbc = new JdbcTemplate(dataSource);
        this.embeddingModel = embeddingModel;
    }

    @Override
    public void run(String... args) {
        Long count = pgJdbc.queryForObject("SELECT COUNT(*) FROM mall_product_catalog", Long.class);
        if (count != null && count > 0) {
            logger.info("向量库已有 {} 个商品，如需重新导入请先清空 mall_product_catalog 和 mall_product_chunks 表", count);
            return;
        }

        // 查总数
        Long total = mysqlJdbc.queryForObject(
            "SELECT COUNT(*) FROM pms_product WHERE delete_status = 0", Long.class);
        if (total == null || total == 0) {
            logger.error("MySQL pms_product 表中没有商品数据");
            return;
        }

        logger.info("========== 开始导入 {} 个商品（每批 {} 个） ==========", total, BATCH_SIZE);
        long t0 = System.currentTimeMillis();

        pgJdbc.execute("DELETE FROM mall_product_chunks");
        pgJdbc.execute("DELETE FROM mall_product_catalog");

        int done = 0;
        int offset = 0;
        int gcCounter = 0;
        
        while (offset < total) {
            // 每处理几批触发一次 GC（减少内存碎片）
            if (gcCounter++ % 5 == 0) {
                System.gc();
            }

            List<ProductRow> batch = loadBatch(offset, BATCH_SIZE);
            if (batch.isEmpty()) break;

            for (ProductRow p : batch) {
                try {
                    importOne(p);
                    done++;
                } catch (Exception e) {
                    logger.error("商品 {} 导入失败: {}", p.productId, e.getMessage());
                }
            }
            
            offset += BATCH_SIZE;
            logger.info("进度: {}/{} ({}%)", done, total,
                total > 0 ? done * 100 / total : 0);
            
            // 立即释放批数据引用
            batch.clear();
            batch = null;
        }

        long elapsed = System.currentTimeMillis() - t0;
        logger.info("========== 导入完成: {} 个商品, 耗时 {}s ==========", done, elapsed / 1000);
    }

    /** 分页读取，避免一次性加载全部到内存 */
    private List<ProductRow> loadBatch(int offset, int limit) {
        String sql = """
            SELECT id, name, brand_name, product_category_name,
                   price, original_price, promotion_price,
                   sub_title, keywords, description, stock, sale, note
            FROM pms_product
            WHERE delete_status = 0
            ORDER BY id
            LIMIT ? OFFSET ?
        """;
        return mysqlJdbc.query(sql, (rs, rowNum) -> {
            ProductRow p = new ProductRow();
            p.productId = rs.getLong("id");
            p.name = rs.getString("name");
            p.brandName = rs.getString("brand_name");
            p.categoryName = rs.getString("product_category_name");
            BigDecimal price = rs.getBigDecimal("price");
            p.price = price != null ? price.toString() : "";
            BigDecimal op = rs.getBigDecimal("original_price");
            p.originalPrice = op != null ? op.toString() : "";
            BigDecimal pp = rs.getBigDecimal("promotion_price");
            p.promotionPrice = pp != null ? pp.toString() : "";
            p.subTitle = rs.getString("sub_title");
            p.keywords = rs.getString("keywords");
            p.description = rs.getString("description");
            p.stock = rs.getInt("stock");
            p.sale = rs.getInt("sale");
            p.note = rs.getString("note");
            return p;
        }, limit, offset);
    }

    private void importOne(ProductRow p) {
        String fullText = buildFullText(p);
        List<String> chunks = splitChunks(fullText);

        // 先插入父表
        Long parentId = insertCatalog(p, fullText);

        // 逐个处理分片，不一次性生成所有向量（减少内存压力）
        for (int i = 0; i < chunks.size(); i++) {
            String chunkText = chunks.get(i);
            Embedding emb = embeddingModel.embed(TextSegment.from(chunkText)).content();
            float[] vec = toFloatArray(emb);
            String vectorStr = arrayToPgVector(vec);

            pgJdbc.update("""
                INSERT INTO mall_product_chunks (parent_id, product_id, chunk_index, chunk_text, embedding, metadata)
                VALUES (?, ?, ?, ?, ?::vector, ?::jsonb)
            """, parentId, p.productId, i, chunkText, vectorStr,
                String.format("{\"product_id\": %d, \"brand_name\": \"%s\", \"category_name\": \"%s\"}",
                    p.productId, nvl2(p.brandName), nvl2(p.categoryName)));

            // 立即释放当前分片的向量引用
            emb = null;
        }
    }

    /** 单独的父表插入方法，便于代码清晰 */
    private Long insertCatalog(ProductRow p, String fullText) {
        return pgJdbc.queryForObject("""
            INSERT INTO mall_product_catalog
                (product_id, product_name, brand_name, category_name, price, original_price,
                 promotion_price, sub_title, keywords, attributes, description, stock, sale, full_text)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            RETURNING id
        """, Long.class,
             p.productId, nvl(p.name), nvl(p.brandName), nvl(p.categoryName),
             p.price, p.originalPrice, p.promotionPrice, nvl(p.subTitle),
             nvl(p.keywords), nvl(p.keywords), nvl(p.description), p.stock, p.sale, fullText);
    }

    private float[] toFloatArray(Embedding emb) {
        List<Float> list = emb.vectorAsList();
        float[] arr = new float[list.size()];
        for (int i = 0; i < list.size(); i++) arr[i] = list.get(i);
        return arr;
    }

    /** 高效拼装 pgvector 格式字符串 [0.1,0.2,...] */
    private String arrayToPgVector(float[] vec) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vec.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(vec[i]);
        }
        sb.append("]");
        return sb.toString();
    }

    private String buildFullText(ProductRow p) {
        StringBuilder sb = new StringBuilder();
        sb.append("商品名称：").append(nvl(p.name)).append("\n");
        sb.append("品牌：").append(nvl(p.brandName)).append("\n");
        sb.append("分类：").append(nvl(p.categoryName)).append("\n");
        sb.append("价格：").append(p.price);
        if (!p.originalPrice.isEmpty()) sb.append("（原价：").append(p.originalPrice).append("）");
        if (!p.promotionPrice.isEmpty()) sb.append("（促销价：").append(p.promotionPrice).append("）");
        sb.append("\n副标题：").append(nvl(p.subTitle));
        sb.append("\n商品特点：").append(nvl(p.keywords));
        sb.append("\n商品备注：").append(nvl(p.note));
        sb.append("\n库存：").append(p.stock);
        sb.append("\n销量：").append(p.sale);
        sb.append("\n商品描述：").append(nvl(p.description));
        return sb.toString();
    }

    private List<String> splitChunks(String text) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isEmpty()) { chunks.add("无详细描述"); return chunks; }
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + 200, text.length());
            if (end < text.length()) {
                int bp = text.lastIndexOf('。', end);
                if (bp > start && bp > end - 50) end = bp + 1;
                else {
                    bp = text.lastIndexOf('\n', end);
                    if (bp > start && bp > end - 50) end = bp + 1;
                }
            }
            chunks.add(text.substring(start, end).trim());
            start = end - 50;
            if (start >= text.length()) break;
            if (start < 0) start = 0;
        }
        return chunks;
    }

    private static String nvl(String s) { return s == null || s.isEmpty() ? "暂无" : s; }
    private static String nvl2(String s) { return s == null || s.isEmpty() ? "" : s.replace("\"", "\\\""); }

    private static class ProductRow {
        long productId;
        String name, brandName, categoryName, price, originalPrice, promotionPrice;
        String subTitle, keywords, description, note;
        int stock, sale;
    }
}
