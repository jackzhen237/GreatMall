package org.example.mallai.rag;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.sql.ResultSet;
import java.util.*;
import java.util.stream.Collectors;

/**
 * RAG 检索服务（基于 PgVector + 父子索引 + 混合检索 + 重排序）
 *
 * <h3>分片策略：父子索引 + 重叠子段</h3>
 * <ul>
 *   <li>父文档 (mall_product_catalog)：保存完整商品信息</li>
 *   <li>子块 (mall_product_chunks)：商品文本拆分为重叠分片，每个分片独立向量化</li>
 *   <li>重叠：每个子块与前一个块有 50 字符的重叠，防止关键信息在边界被切断</li>
 * </ul>
 *
 * <h3>检索策略：元数据 + 混合检索</h3>
 * <ul>
 *   <li>向量检索：基于语义相似度搜索子块</li>
 *   <li>关键词检索：使用 pg_trgm 三元组匹配商品名/关键词</li>
 *   <li>元数据过滤：支持品牌、分类、价格区间筛选</li>
 *   <li>混合加权：融合向量分 + 关键词分 + 元数据匹配分</li>
 * </ul>
 *
 * <h3>重排序</h3>
 * <ul>
 *   <li>子块按 parent_id 分组聚合</li>
 *   <li>综合向量相似度 + 关键词命中 + 元数据相关性计算父文档得分</li>
 *   <li>按得分降序返回</li>
 * </ul>
 */
@Service
public class RagService {

    private static final Logger logger = LoggerFactory.getLogger(RagService.class);

    private static final int CHUNK_SIZE = 200;
    private static final int CHUNK_OVERLAP = 50;
    private static final double MIN_SIMILARITY = 0.35;

    private final EmbeddingModel embeddingModel;
    private final ChatLanguageModel chatModel;
    private final JdbcTemplate jdbc;
    private final RestTemplate restTemplate;

    @Value("${reranker.url:http://localhost:9999}")
    private String rerankerUrl;

    public RagService(EmbeddingModel embeddingModel,
                       ChatLanguageModel chatModel,
                       @Qualifier("pgJdbcTemplate") JdbcTemplate jdbc,
                       RestTemplate restTemplate) {
        this.embeddingModel = embeddingModel;
        this.chatModel = chatModel;
        this.jdbc = jdbc;
        this.restTemplate = restTemplate;
    }

    // ==================== 文档入库 ====================

    /**
     * 将商品文档以父子索引 + 重叠分片的方式存入 pgvector
     */
    public void addProductDocument(Document document) {
        Metadata metadata = document.metadata();
        String productId = metadata.getString("productId");
        String brandName = metadata.getString("brandName");
        String categoryName = metadata.getString("categoryName");
        String price = metadata.getString("price");
        String originalPrice = metadata.getString("originalPrice");
        String promotionPrice = metadata.getString("promotionPrice");
        String subTitle = metadata.getString("subTitle");
        String keywords = metadata.getString("keywords");
        String attributes = metadata.getString("attributes");
        String description = metadata.getString("description");
        String stock = metadata.getString("stock");
        String sale = metadata.getString("sale");
        String productName = metadata.getString("productName");

        String fullText = document.text();

        // 1. 插入父文档
        jdbc.update("""
            INSERT INTO mall_product_catalog
                (product_id, product_name, brand_name, category_name, price, original_price,
                 promotion_price, sub_title, keywords, attributes, description, stock, sale, full_text)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """, Long.parseLong(productId), productName, brandName, categoryName, price,
             originalPrice, promotionPrice, subTitle, keywords, attributes, description,
             stock != null ? Integer.parseInt(stock) : 0,
             sale != null ? Integer.parseInt(sale) : 0,
             fullText);

        Long parentId = jdbc.queryForObject("SELECT currval(pg_get_serial_sequence('mall_product_catalog', 'id'))", Long.class);

        // 2. 将文本切分为重叠子块
        List<String> chunks = splitIntoOverlappingChunks(fullText);

        // 3. 为每个子块生成向量并插入
        for (int i = 0; i < chunks.size(); i++) {
            String chunkText = chunks.get(i);
            TextSegment segment = TextSegment.from(chunkText);
            Embedding embedding = embeddingModel.embed(segment).content();
            // Convert embedding to pgvector format string: [0.123, -0.456, ...]
            String vectorStr = embedding.vectorAsList().stream()
                    .map(String::valueOf)
                    .collect(Collectors.joining(",", "[", "]"));

            jdbc.update("""
                INSERT INTO mall_product_chunks (parent_id, product_id, chunk_index, chunk_text, embedding, metadata)
                VALUES (?, ?, ?, ?, ?::vector, ?::jsonb)
            """, parentId, Long.parseLong(productId), i, chunkText, vectorStr,
                buildChunkMetadata(productId, brandName, categoryName, price, keywords));
        }

        logger.debug("商品 {} 入库完成，父ID={}，子块数={}", productName, parentId, chunks.size());
    }

    public void addDocuments(List<Document> documents) {
        for (Document doc : documents) {
            try {
                addProductDocument(doc);
            } catch (Exception e) {
                logger.error("商品文档入库失败: {}", doc.metadata().getString("productName"), e);
            }
        }
    }

    /**
     * 重叠分片：将文本按 CHUNK_SIZE 切分，相邻块重叠 CHUNK_OVERLAP 字符
     */
    private List<String> splitIntoOverlappingChunks(String text) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            chunks.add("无详细描述");
            return chunks;
        }

        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + CHUNK_SIZE, text.length());
            // 尽量在句号、换行处断开
            if (end < text.length()) {
                int breakPoint = text.lastIndexOf('。', end);
                if (breakPoint > start && breakPoint > end - 50) {
                    end = breakPoint + 1;
                } else {
                    breakPoint = text.lastIndexOf('\n', end);
                    if (breakPoint > start && breakPoint > end - 50) {
                        end = breakPoint + 1;
                    }
                }
            }
            chunks.add(text.substring(start, end).trim());
            // 已处理完所有文本，终止循环
            if (end >= text.length()) break;
            start = end - CHUNK_OVERLAP;
            if (start >= text.length()) break;
            if (start < 0) start = 0;
        }
        return chunks;
    }

    private String buildChunkMetadata(String productId, String brandName,
                                       String categoryName, String price, String keywords) {
        return String.format(
            "{\"product_id\": %s, \"brand_name\": \"%s\", \"category_name\": \"%s\", \"price\": \"%s\", \"keywords\": \"%s\"}",
            productId,
            brandName != null ? brandName.replace("\"", "\\\"") : "",
            categoryName != null ? categoryName.replace("\"", "\\\"") : "",
            price != null ? price : "",
            keywords != null ? keywords.replace("\"", "\\\"") : "");
    }

    // ==================== 检索 ====================

    /**
     * 查询预处理：使用 LLM 从自然语言问句中提取商品检索关键词
     * 避免无关口语词汇稀释 embedding 语义向量、破坏 FTS 分词和三元组匹配精度。
     * 例如："你这里有没有将强这个商品" → "将强"
     *       "帮我找一下华为的手机，预算3000左右" → "华为手机 3000元"
     */
    private String preprocessQuery(String query) {
        if (query == null || query.isEmpty()) return query;

        // 先尝试 LLM 提取关键词
        String keywords = extractKeywords(query);
        if (keywords != null && !keywords.isEmpty() && !keywords.equals(query)) {
            logger.info("AI提取关键词: '{}' → '{}'", query, keywords);
            return keywords;
        }

        // LLM 提取失败或无效，回退到正则清洗
        String cleaned = query
            .replaceAll("你[们这]?里有[没]?有", "")
            .replaceAll("有没有", "")
            .replaceAll("我想[要买查找看]?", "")
            .replaceAll("帮我[查找搜]一?[下]", "")
            .replaceAll("[这那]个商品", "")
            .replaceAll("[这那]款[商产]品", "")
            .replaceAll("[吗呢啊呀哦吧]?[？?。.]?$", "")
            .trim();

        if (cleaned.isEmpty() || cleaned.length() < 2) return query;

        logger.info("查询预处理(正则): '{}' → '{}'", query, cleaned);
        return cleaned;
    }

    /**
     * 使用 LLM 提取用户查询中的商品关键词
     * 提示词要求模型只返回关键词，不添加任何解释
     */
    private String extractKeywords(String query) {
        try {
            String prompt = """
                请从以下用户提问中提取用于商品搜索的关键词。
                只返回关键词本身，不要添加任何解释、标点或多余文字。
                
                示例：
                用户：你这里有没有将强这个商品
                关键词：将强
                
                用户：帮我找一下华为的手机，预算3000左右
                关键词：华为手机 3000元
                
                用户：我想买一台笔记本电脑
                关键词：笔记本电脑
                
                用户：%s
                关键词：""".formatted(query);

            String result = chatModel.generate(prompt).trim();

            // 清理结果：去除多余空格、引号、换行
            result = result.replaceAll("^[" + '"' + "'\\s]+", "")
                          .replaceAll("[" + '"' + "'\\s]+$", "")
                          .replaceAll("\\s+", " ")
                          .trim();

            // 验证结果有效性：不能太短，也不能比原句还长
            if (result.length() < 2 || result.length() > query.length()) {
                return null;
            }

            return result;
        } catch (Exception e) {
            logger.warn("LLM提取关键词失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 混合检索：语义向量 + FTS 精准匹配 + 元数据过滤 → 重排序
     *
     * 三路召回：
     * 1. pgvector 语义向量（权重 0.5）
     * 2. PostgreSQL FTS 全文检索（权重 0.3）
     * 3. pg_trgm 三元组模糊匹配（权重 0.2）
     */
    public List<RetrievalResult> hybridSearch(String query, int topK, Map<String, String> filters) {
        // 预处理查询，剔除口语化冗余，提取核心关键词
        String processedQuery = preprocessQuery(query);

        Embedding queryEmbedding = embeddingModel.embed(TextSegment.from(processedQuery)).content();
        String vectorStr = queryEmbedding.vectorAsList().stream()
                .map(String::valueOf)
                .collect(Collectors.joining(",", "[", "]"));

        // 三路召回（使用预处理后的关键词，提升语义+FTS+三元组匹配精度）
        List<ChunkHit> vectorHits = vectorSearch(vectorStr, topK * 3, filters);
        List<ChunkHit> ftsHits = ftsSearch(processedQuery, topK * 2, filters);
        List<ChunkHit> trigramHits = trigramSearch(processedQuery, topK, filters);

        // 合并去重，给 reranker 更多候选
        List<ChunkHit> allHits = deduplicateByParent(vectorHits, ftsHits, trigramHits, topK * 3);

        // BGE 重排序
        List<RetrievalResult> results = bgeRerank(query, allHits, topK);

        if (results.isEmpty()) {
            // BGE 不可用时回退到加权融合
            logger.warn("BGE Reranker 不可用，回退到加权融合");
            results = mergeAndRerank(vectorHits, ftsHits, trigramHits, topK);
            logger.info("检索 '{}' 返回 {} 个结果（加权融合，BGE 降级）", query, results.size());
        } else {
            logger.info("检索 '{}' 返回 {} 个结果（BGE 重排序）", query, results.size());
        }

        // 输出详细检索结果到控制台
        StringBuilder sb = new StringBuilder();
        sb.append("\n========== 检索结果详情 ==========\n");
        sb.append(String.format("查询词: %s\n", query));
        sb.append(String.format("预处理后: %s\n", processedQuery));
        sb.append(String.format("返回数量: %d\n", results.size()));
        sb.append("-----------------------------------\n");
        for (int i = 0; i < results.size(); i++) {
            RetrievalResult r = results.get(i);
            sb.append(String.format("【%d】评分: %.4f\n", i + 1, r.score()));
            sb.append(String.format("   商品ID: %d\n", r.productId()));
            sb.append(String.format("   商品名: %s\n", r.productName()));
            sb.append(String.format("   品牌: %s\n", r.brandName()));
            sb.append(String.format("   分类: %s\n", r.categoryName()));
            sb.append(String.format("   价格: %s\n", r.price()));
            sb.append(String.format("   文本预览: %s\n", 
                r.text() != null && r.text().length() > 100 ? r.text().substring(0, 100) + "..." : r.text()));
            sb.append("-----------------------------------\n");
        }
        sb.append("===================================\n");
        logger.info(sb.toString());

        return results;
    }

    /**
     * 三路召回结果按 parentId 去重，保留每路中相似度最高的命中
     */
    private List<ChunkHit> deduplicateByParent(
            List<ChunkHit> vectorHits, List<ChunkHit> ftsHits,
            List<ChunkHit> trigramHits, int limit) {
        Map<Long, ChunkHit> map = new LinkedHashMap<>();
        for (ChunkHit h : vectorHits) {
            map.merge(h.parentId, h, (a, b) -> a.similarity >= b.similarity ? a : b);
        }
        for (ChunkHit h : ftsHits) {
            map.merge(h.parentId, h, (a, b) -> a.similarity >= b.similarity ? a : b);
        }
        for (ChunkHit h : trigramHits) {
            map.merge(h.parentId, h, (a, b) -> a.similarity >= b.similarity ? a : b);
        }
        return map.values().stream().limit(limit).collect(Collectors.toList());
    }

    /**
     * 调用 BGE-Reranker 模型对候选结果重排序
     */
    private List<RetrievalResult> bgeRerank(String query, List<ChunkHit> hits, int topK) {
        List<String> docs = hits.stream()
                .map(this::formatProductText)
                .collect(Collectors.toList());

        RerankRequest request = new RerankRequest(query, docs, topK);
        RerankResponse response = callRerankerApi(request);

        if (response.results == null || response.results.isEmpty()) {
            return Collections.emptyList();
        }

        List<RetrievalResult> results = new ArrayList<>();
        for (RerankResponse.Result r : response.results) {
            if (r.index >= hits.size()) continue;
            ChunkHit hit = hits.get(r.index);
            results.add(new RetrievalResult(
                formatProductText(hit),
                r.score,
                hit.productId,
                hit.productName,
                hit.brandName,
                hit.categoryName,
                hit.price
            ));
        }
        return results;
    }

    private RerankResponse callRerankerApi(RerankRequest request) {
        String url = rerankerUrl + "/rerank";
        try {
            ResponseEntity<RerankResponse> response = restTemplate.postForEntity(
                    url, request, RerankResponse.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody();
            }
            logger.warn("Reranker HTTP 状态异常: {}", response.getStatusCode());
        } catch (Exception e) {
            logger.error("调用 Reranker 失败: {}", e.getMessage());
        }
        RerankResponse fallback = new RerankResponse();
        fallback.results = Collections.emptyList();
        return fallback;
    }

    /**
     * 向量检索：基于余弦相似度搜索子块
     */
    private List<ChunkHit> vectorSearch(String vectorStr, int limit, Map<String, String> filters) {
        StringBuilder sql = new StringBuilder("""
            SELECT c.id, c.parent_id, c.product_id, c.chunk_text, c.metadata,
                   1 - (c.embedding <=> ?::vector) AS similarity,
                   p.product_name, p.brand_name, p.category_name, p.price,
                   p.original_price, p.promotion_price, p.sub_title, p.keywords,
                   p.description, p.stock, p.sale, p.full_text
            FROM mall_product_chunks c
            JOIN mall_product_catalog p ON c.parent_id = p.id
            WHERE 1 - (c.embedding <=> ?::vector) >= ?
        """);

        List<Object> params = new ArrayList<>();
        params.add(vectorStr);
        params.add(vectorStr);
        params.add(MIN_SIMILARITY);

        appendMetadataFilters(sql, params, filters);

        sql.append(" ORDER BY similarity DESC LIMIT ?");
        params.add(limit);

        return jdbc.query(sql.toString(), ps -> {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
        }, (rs, rowNum) -> mapChunkHit(rs, "vector"));
    }

    /**
     * 精准检索：使用 pg_trgm strict_word_similarity（中英文通用）
     *
     * strict_word_similarity 天然支持中英文：把字符串拆成 trigram 比较，
     * 查询词越像目标文本的子串，得分越高。不需要分词器。
     */
    private List<ChunkHit> ftsSearch(String query, int limit, Map<String, String> filters) {
        StringBuilder sql = new StringBuilder("""
            SELECT DISTINCT ON (c.parent_id)
                   c.id, c.parent_id, c.product_id, c.chunk_text, c.metadata,
                   GREATEST(
                       COALESCE(strict_word_similarity(?, p.product_name), 0),
                       COALESCE(strict_word_similarity(?, p.keywords), 0),
                       COALESCE(strict_word_similarity(?, p.description), 0)
                   ) AS similarity,
                   p.product_name, p.brand_name, p.category_name, p.price,
                   p.original_price, p.promotion_price, p.sub_title, p.keywords,
                   p.description, p.stock, p.sale, p.full_text
            FROM mall_product_chunks c
            JOIN mall_product_catalog p ON c.parent_id = p.id
            WHERE p.product_name ILIKE ? OR p.keywords ILIKE ? OR p.description ILIKE ?
        """);

        String likeParam = "%" + query + "%";
        List<Object> params = new ArrayList<>();
        params.add(query);  // strict_word_similarity arg 1 (product_name)
        params.add(query);  // strict_word_similarity arg 2 (keywords)
        params.add(query);  // strict_word_similarity arg 3 (description)
        params.add(likeParam);  // WHERE ILIKE product_name
        params.add(likeParam);  // WHERE ILIKE keywords
        params.add(likeParam);  // WHERE ILIKE description

        appendMetadataFilters(sql, params, filters);
        sql.append(" ORDER BY c.parent_id, similarity DESC LIMIT ?");
        params.add(limit);

        return jdbc.query(sql.toString(), ps -> {
            for (int i = 0; i < params.size(); i++) ps.setObject(i + 1, params.get(i));
        }, (rs, rowNum) -> mapChunkHit(rs, "fts"));
    }

    /**
     * 模糊检索：ILIKE 硬匹配 + pg_trgm 相似度排序
     * 先保证召回（ILIKE 不漏），再保证排序（similarity 打分）
     */
    private List<ChunkHit> trigramSearch(String query, int limit, Map<String, String> filters) {
        String likeParam = "%" + query + "%";
        StringBuilder sql = new StringBuilder("""
            SELECT DISTINCT ON (c.parent_id)
                   c.id, c.parent_id, c.product_id, c.chunk_text, c.metadata,
                   GREATEST(
                       COALESCE(similarity(p.product_name, ?), 0),
                       COALESCE(similarity(p.keywords, ?), 0),
                       CASE WHEN p.product_name ILIKE ? THEN 0.8 ELSE 0 END,
                       CASE WHEN p.keywords ILIKE ? THEN 0.8 ELSE 0 END
                   ) AS similarity,
                   p.product_name, p.brand_name, p.category_name, p.price,
                   p.original_price, p.promotion_price, p.sub_title, p.keywords,
                   p.description, p.stock, p.sale, p.full_text
            FROM mall_product_chunks c
            JOIN mall_product_catalog p ON c.parent_id = p.id
            WHERE (p.product_name ILIKE ? OR p.keywords ILIKE ? OR p.description ILIKE ?)
        """);

        List<Object> params = new ArrayList<>();
        params.add(query);  // similarity arg 1
        params.add(query);  // similarity arg 2
        params.add(likeParam);  // CASE WHEN product_name ILIKE
        params.add(likeParam);  // CASE WHEN keywords ILIKE
        params.add(likeParam);  // WHERE product_name ILIKE
        params.add(likeParam);  // WHERE keywords ILIKE
        params.add(likeParam);  // WHERE description ILIKE

        appendMetadataFilters(sql, params, filters);

        sql.append(" ORDER BY c.parent_id, similarity DESC LIMIT ?");
        params.add(limit);

        return jdbc.query(sql.toString(), ps -> {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
        }, (rs, rowNum) -> mapChunkHit(rs, "trigram"));
    }

    private void appendMetadataFilters(StringBuilder sql, List<Object> params, Map<String, String> filters) {
        if (filters == null || filters.isEmpty()) return;

        if (filters.containsKey("brand_name")) {
            sql.append(" AND p.brand_name ILIKE ?");
            params.add("%" + filters.get("brand_name") + "%");
        }
        if (filters.containsKey("category_name")) {
            sql.append(" AND p.category_name ILIKE ?");
            params.add("%" + filters.get("category_name") + "%");
        }
        if (filters.containsKey("min_price")) {
            sql.append(" AND CAST(REGEXP_REPLACE(p.price, '[^0-9.]', '', 'g') AS NUMERIC) >= ?");
            params.add(Double.parseDouble(filters.get("min_price")));
        }
        if (filters.containsKey("max_price")) {
            sql.append(" AND CAST(REGEXP_REPLACE(p.price, '[^0-9.]', '', 'g') AS NUMERIC) <= ?");
            params.add(Double.parseDouble(filters.get("max_price")));
        }
    }

    private ChunkHit mapChunkHit(ResultSet rs, String source) {
        try {
            ChunkHit hit = new ChunkHit();
            hit.id = rs.getLong("id");
            hit.parentId = rs.getLong("parent_id");
            hit.productId = rs.getLong("product_id");
            hit.chunkText = rs.getString("chunk_text");
            hit.similarity = rs.getDouble("similarity");
            hit.source = source;

            hit.productName = rs.getString("product_name");
            hit.brandName = rs.getString("brand_name");
            hit.categoryName = rs.getString("category_name");
            hit.price = rs.getString("price");
            hit.originalPrice = rs.getString("original_price");
            hit.promotionPrice = rs.getString("promotion_price");
            hit.subTitle = rs.getString("sub_title");
            hit.keywords = rs.getString("keywords");
            hit.description = rs.getString("description");
            hit.stock = rs.getInt("stock");
            hit.sale = rs.getInt("sale");
            hit.fullText = rs.getString("full_text");
            return hit;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ==================== 重排序 ====================

    /**
     * 三路召回合并 + RRF 重排序
     *
     * RRF 公式：score = Σ 1/(k + rank_i)，k=60
     * 三路各自独立排名，RRF 按排名累加得分，不依赖原始分数的量纲
     */
    private List<RetrievalResult> mergeAndRerank(
            List<ChunkHit> vectorHits, List<ChunkHit> ftsHits,
            List<ChunkHit> trigramHits, int topK) {

        final double k = 60.0; // RRF 平滑常数

        Map<Long, Double> rrfScores = new LinkedHashMap<>();
        Map<Long, ChunkHit> parentBestHit = new LinkedHashMap<>();

        // 各通道按原始相似度排序后取排名
        List<ChunkHit> sortedVector = sortBySimilarity(vectorHits);
        List<ChunkHit> sortedFts = sortBySimilarity(ftsHits);
        List<ChunkHit> sortedTrigram = sortBySimilarity(trigramHits);

        // 向量检索：rank 从 1 开始
        for (int i = 0; i < sortedVector.size(); i++) {
            accumulateRrf(rrfScores, parentBestHit, sortedVector.get(i), 1.0 / (k + i + 1));
        }
        // FTS 全文检索
        for (int i = 0; i < sortedFts.size(); i++) {
            accumulateRrf(rrfScores, parentBestHit, sortedFts.get(i), 1.0 / (k + i + 1));
        }
        // trigram 三元组
        for (int i = 0; i < sortedTrigram.size(); i++) {
            accumulateRrf(rrfScores, parentBestHit, sortedTrigram.get(i), 1.0 / (k + i + 1));
        }

        // 按 RRF 得分降序
        return rrfScores.entrySet().stream()
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .limit(topK)
                .map(entry -> {
                    ChunkHit hit = parentBestHit.get(entry.getKey());
                    return new RetrievalResult(
                        formatProductText(hit),
                        entry.getValue(),
                        hit.productId,
                        hit.productName,
                        hit.brandName,
                        hit.categoryName,
                        hit.price
                    );
                })
                .collect(Collectors.toList());
    }

    private List<ChunkHit> sortBySimilarity(List<ChunkHit> hits) {
        return hits.stream()
                .sorted(Comparator.comparingDouble((ChunkHit h) -> h.similarity).reversed())
                .collect(Collectors.toList());
    }

    private void accumulateRrf(Map<Long, Double> scores, Map<Long, ChunkHit> bestHits,
                                ChunkHit hit, double rrfScore) {
        Long parentId = hit.parentId;
        scores.merge(parentId, rrfScore, Double::sum);
        // 保留相似度最高的那个 hit
        bestHits.merge(parentId, hit, (a, b) -> a.similarity >= b.similarity ? a : b);
    }

    /**
     * 格式化商品文本（用于构建 Prompt 上下文）
     */
    private String formatProductText(ChunkHit hit) {
        StringBuilder sb = new StringBuilder();
        sb.append("商品名称：").append(nvl(hit.productName));
        sb.append("\n品牌：").append(nvl(hit.brandName));
        sb.append("\n分类：").append(nvl(hit.categoryName));
        sb.append("\n价格：").append(nvl(hit.price));
        if (hit.originalPrice != null && !hit.originalPrice.isEmpty()) {
            sb.append("（原价：").append(hit.originalPrice).append("）");
        }
        if (hit.promotionPrice != null && !hit.promotionPrice.isEmpty()) {
            sb.append("（促销价：").append(hit.promotionPrice).append("）");
        }
        if (hit.subTitle != null && !hit.subTitle.isEmpty()) {
            sb.append("\n副标题：").append(hit.subTitle);
        }
        sb.append("\n库存：").append(hit.stock);
        sb.append("\n销量：").append(hit.sale);
        if (hit.keywords != null && !hit.keywords.isEmpty()) {
            sb.append("\n商品特点：").append(hit.keywords);
        }
        if (hit.description != null && !hit.description.isEmpty()) {
            sb.append("\n商品描述：").append(truncate(hit.description, 300));
        }
        return sb.toString();
    }

    // ==================== 便捷方法（兼容旧接口） ====================

    public void addDocument(Document document) {
        addProductDocument(document);
    }

    public List<String> retrieve(String query, int topK) {
        return hybridSearch(query, topK, null).stream()
                .map(RetrievalResult::text)
                .collect(Collectors.toList());
    }

    public List<RetrievalResult> retrieveWithScore(String query, int topK) {
        return hybridSearch(query, topK, null);
    }

    /**
     * 构建上下文字符串（供 LLM Prompt 使用）
     */
    public String buildContext(String userQuestion, int topK) {
        List<RetrievalResult> results = hybridSearch(userQuestion, topK, null);

        if (results.isEmpty()) {
            return "";
        }

        StringBuilder context = new StringBuilder();
        context.append("【重要】以下商品信息均来自商城真实数据库检索结果，相关度评分已在每个商品标题后标注。\n");
        context.append("请充分利用这些真实商品信息回答用户问题。这些就是商城的实际商品，无需质疑其真实性。\n\n");

        for (int i = 0; i < results.size(); i++) {
            RetrievalResult r = results.get(i);
            context.append(String.format("【商品 %d】（相关度评分：%.2f，评分越高表示与用户问题越相关）\n%s\n\n", i + 1, r.score(), r.text()));
        }

        context.append("回答要求：\n");
        context.append("1. 必须基于上述商品的真实信息进行回答，优先引用具体商品的价格、规格、库存等信息\n");
        context.append("2. 如果多个商品都相关，应综合这些商品信息给出完整回答\n");
        context.append("3. 只能回答与商城商品相关的问题，严禁编造不存在的商品、价格、促销信息\n");
        context.append("4. 当用户询问的商品确实不在检索结果中时，明确告知用户当前没有找到符合条件的商品\n");

        return context.toString();
    }

    public void clear() {
        jdbc.execute("DELETE FROM mall_product_chunks");
        jdbc.execute("DELETE FROM mall_product_catalog");
        logger.info("向量知识库已清空");
    }

    /** 返回已入库的商品数量 */
    public long getProductCount() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM mall_product_catalog", Long.class);
        return count != null ? count : 0;
    }

    /** 全量重建知识库：清空后重新导入 */
    public void rebuild(List<Document> documents) {
        logger.info("开始全量重建知识库，文档数: {}", documents.size());
        clear();
        addDocuments(documents);
        logger.info("知识库重建完成，共 {} 个商品", getProductCount());
    }

    // ==================== 数据类 ====================

    private static class ChunkHit {
        long id, parentId, productId;
        double similarity;
        String chunkText, source, fullText;
        String productName, brandName, categoryName, price, originalPrice, promotionPrice;
        String subTitle, keywords, description;
        int stock, sale;
    }

    public record RetrievalResult(
        String text,
        double score,
        long productId,
        String productName,
        String brandName,
        String categoryName,
        String price
    ) {}

    // ==================== Reranker DTO ====================

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    private static class RerankRequest {
        private String query;
        private List<String> documents;
        private Integer topK;
    }

    @Data
    private static class RerankResponse {
        private List<Result> results;

        @Data
        public static class Result {
            private int index;
            private double score;
            private String text;
        }
    }

    // ==================== 工具方法 ====================

    private static String nvl(String s) {
        return s == null || s.isEmpty() ? "暂无" : s;
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) return "暂无";
        return s.length() <= maxLen ? s : s.substring(0, maxLen) + "...";
    }
}
