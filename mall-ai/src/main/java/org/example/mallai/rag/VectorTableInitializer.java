package org.example.mallai.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 混合检索索引表初始化器（在知识库加载前执行）
 *
 * 表结构：
 * - mall_product_catalog: 父表，含 tsvector 全文检索列（精准匹配）
 * - mall_product_chunks:  子块表，含 pgvector 向量列（语义检索）
 */
@Component
@Order(1)
public class VectorTableInitializer implements CommandLineRunner {

    private static final Logger logger = LoggerFactory.getLogger(VectorTableInitializer.class);
    @Value("${pgvector.dimension:1024}")
    private int dimension;

    private final JdbcTemplate jdbc;

    public VectorTableInitializer(@Qualifier("pgJdbcTemplate") JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(String... args) {
        logger.info("正在初始化混合检索索引表（pgvector + FTS）...");

        jdbc.execute("CREATE EXTENSION IF NOT EXISTS vector");
        jdbc.execute("CREATE EXTENSION IF NOT EXISTS pg_trgm");

        // 父表
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS mall_product_catalog (
                id              BIGSERIAL PRIMARY KEY,
                product_id      BIGINT NOT NULL,
                product_name    VARCHAR(500),
                brand_name      VARCHAR(200),
                category_name   VARCHAR(200),
                price           VARCHAR(50),
                original_price  VARCHAR(50),
                promotion_price VARCHAR(50),
                sub_title       VARCHAR(500),
                keywords        TEXT,
                attributes      TEXT,
                description     TEXT,
                stock           INTEGER DEFAULT 0,
                sale            INTEGER DEFAULT 0,
                full_text       TEXT NOT NULL,
                fts_vector      tsvector,
                created_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                updated_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
        """);

        // 添加 FTS 列（幂等：如果表已存在但没有该列）
        try {
            jdbc.execute("ALTER TABLE mall_product_catalog ADD COLUMN IF NOT EXISTS fts_vector tsvector");
        } catch (Exception e) {
            logger.debug("fts_vector 列已存在或添加失败: {}", e.getMessage());
        }

        // 子块表
        jdbc.execute(String.format("""
            CREATE TABLE IF NOT EXISTS mall_product_chunks (
                id              BIGSERIAL PRIMARY KEY,
                parent_id       BIGINT NOT NULL REFERENCES mall_product_catalog(id) ON DELETE CASCADE,
                product_id      BIGINT NOT NULL,
                chunk_index     INTEGER NOT NULL,
                chunk_text      TEXT NOT NULL,
                embedding       vector(%d),
                metadata        JSONB DEFAULT '{}'::jsonb,
                created_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
        """, dimension));

        // 语义检索索引（pgvector IVFFlat）
        jdbc.execute("""
            CREATE INDEX IF NOT EXISTS idx_chunks_embedding
            ON mall_product_chunks USING ivfflat (embedding vector_cosine_ops) WITH (lists = 100)
        """);

        // 精准检索索引（PostgreSQL FTS GIN）
        jdbc.execute("""
            CREATE INDEX IF NOT EXISTS idx_catalog_fts
            ON mall_product_catalog USING gin(fts_vector)
        """);

        // 业务索引
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_chunks_parent_id ON mall_product_chunks(parent_id)");
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_chunks_product_id ON mall_product_chunks(product_id)");
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_catalog_product_id ON mall_product_catalog(product_id)");
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_catalog_brand_name ON mall_product_catalog(brand_name)");
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_catalog_category_name ON mall_product_catalog(category_name)");

        // 创建触发器：更新 full_text 时自动更新 fts_vector
        jdbc.execute("""
            CREATE OR REPLACE FUNCTION update_catalog_fts() RETURNS trigger AS $$
            BEGIN
                NEW.fts_vector := to_tsvector('english', COALESCE(NEW.product_name, '')
                    || ' ' || COALESCE(NEW.brand_name, '')
                    || ' ' || COALESCE(NEW.category_name, '')
                    || ' ' || COALESCE(NEW.keywords, '')
                    || ' ' || COALESCE(NEW.description, ''));
                RETURN NEW;
            END;
            $$ LANGUAGE plpgsql
        """);
        jdbc.execute("""
            DROP TRIGGER IF EXISTS trg_catalog_fts ON mall_product_catalog
        """);
        jdbc.execute("""
            CREATE TRIGGER trg_catalog_fts
            BEFORE INSERT OR UPDATE ON mall_product_catalog
            FOR EACH ROW EXECUTE FUNCTION update_catalog_fts()
        """);

        // 为已有数据初始化 fts_vector
        jdbc.execute("""
            UPDATE mall_product_catalog SET fts_vector = to_tsvector('simple',
                COALESCE(product_name, '') || ' ' || COALESCE(brand_name, '') || ' ' ||
                COALESCE(category_name, '') || ' ' || COALESCE(keywords, '') || ' ' ||
                COALESCE(description, ''))
            WHERE fts_vector IS NULL
        """);

        logger.info("混合检索索引表初始化完成（pgvector 语义 + FTS 精准）");
    }
}
