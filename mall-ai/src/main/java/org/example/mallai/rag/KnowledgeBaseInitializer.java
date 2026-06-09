package org.example.mallai.rag;

import org.example.mall_tiny01.dto.PageResult;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.feign.PmsFeignClient;
import org.example.mall_tiny01.mbg.model.PmsProduct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 知识库初始化器
 *
 * 启动时从 mall-pms 拉取全量商品，通过 ProductVectorSyncService 导入 pgvector + FTS。
 * 已有数据则跳过（避免每次重启全量重建）。
 */
@Component
@Order(2)
public class KnowledgeBaseInitializer implements CommandLineRunner {

    private static final Logger logger = LoggerFactory.getLogger(KnowledgeBaseInitializer.class);

    private final RagService ragService;
    private final ProductVectorSyncService syncService;
    private final PmsFeignClient pmsFeignClient;

    public KnowledgeBaseInitializer(RagService ragService,
                                     ProductVectorSyncService syncService,
                                     PmsFeignClient pmsFeignClient) {
        this.ragService = ragService;
        this.syncService = syncService;
        this.pmsFeignClient = pmsFeignClient;
    }

    @Override
    public void run(String... args) {
        long count = ragService.getProductCount();
        if (count > 0) {
            logger.info("知识库已有 {} 个商品，跳过初始化", count);
            return;
        }

        logger.info("知识库为空，开始首次初始化（通过 Feign 调用 mall-pms）...");
        long t0 = System.currentTimeMillis();

        try {
            int page = 1, pageSize = 100, totalProducts = 0;
            boolean hasMore = true;

            while (hasMore) {
                hasMore = processPage(page, pageSize);
                totalProducts += pageSize; // 粗略计数，实际以结束为准
                page++;
            }

            // 重新统计实际处理数量
            long finalCount = ragService.getProductCount();
            if (finalCount == 0) {
                logger.error("从 mall-pms 未拉取到任何商品！请检查：1) Nacos 是否运行 2) mall-pms 是否注册到 Nacos 3) pms 数据库中是否有商品数据");
                return;
            }

            logger.info("知识库初始化完成：{} 个商品，耗时 {}ms", finalCount, System.currentTimeMillis() - t0);
        } catch (Exception e) {
            logger.error("知识库初始化异常：{} - {}", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    /**
     * 拉取一页并处理，返回是否还有下一页
     */
    private boolean processPage(int page, int pageSize) {
        try {
            Result<PageResult<PmsProduct>> r = pmsFeignClient.listProducts(page, pageSize);
            if (r == null) {
                logger.error("第{}页 Feign 返回 null —— mall-pms 可能未注册到 Nacos", page);
                return false;
            }
            if (r.getCode() == null || r.getCode() != 200) {
                logger.error("第{}页 PMS 返回 code={} message={}", page, r.getCode(), r.getMessage());
                return false;
            }
            if (r.getData() == null || r.getData().getList() == null || r.getData().getList().isEmpty()) {
                logger.info("第{}页无数据，拉取结束", page);
                return false;
            }

            List<PmsProduct> batch = r.getData().getList();
            logger.info("第{}页拉取 {} 个商品，开始同步...", page, batch.size());

            // 每批 100 条处理完即释放，不驻留内存
            syncService.syncAll(batch);

            Long total = r.getData().getTotal();
            int processed = page * pageSize;
            // 如果还有剩余未处理，继续
            if (total != null && processed >= total) {
                return false;
            }
            return true;
        } catch (Exception e) {
            logger.error("第{}页处理异常：{} - {}", page, e.getClass().getSimpleName(), e.getMessage());
            return false;
        }
    }

    /**
     * 获取所有商品（用于知识库重建）
     */
    public List<PmsProduct> fetchAll() {
        List<PmsProduct> allProducts = new java.util.ArrayList<>();
        int page = 1, pageSize = 100;
        boolean hasMore = true;

        while (hasMore) {
            try {
                Result<PageResult<PmsProduct>> r = pmsFeignClient.listProducts(page, pageSize);
                if (r == null || r.getCode() == null || r.getCode() != 200) {
                    logger.error("第{}页获取失败", page);
                    break;
                }
                if (r.getData() == null || r.getData().getList() == null || r.getData().getList().isEmpty()) {
                    break;
                }

                List<PmsProduct> batch = r.getData().getList();
                allProducts.addAll(batch);
                logger.info("第{}页拉取 {} 个商品", page, batch.size());

                Long total = r.getData().getTotal();
                int processed = page * pageSize;
                if (total != null && processed >= total) {
                    break;
                }
                page++;
            } catch (Exception e) {
                logger.error("第{}页获取异常：{} - {}", page, e.getClass().getSimpleName(), e.getMessage());
                break;
            }
        }

        return allProducts;
    }
}
