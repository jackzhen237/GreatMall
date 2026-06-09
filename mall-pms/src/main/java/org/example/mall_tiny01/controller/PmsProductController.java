package org.example.mall_tiny01.controller;

import io.swagger.annotations.ApiOperation;
import org.example.mall_tiny01.dto.PageResult;
import org.example.mall_tiny01.dto.PmsProductParam;
import org.example.mall_tiny01.dto.PmsProductResult;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.mbg.model.PmsProduct;
import org.example.mall_tiny01.service.PmsProductService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/product")
public class PmsProductController {
    @Autowired
    private PmsProductService pmsProductService;

    @GetMapping("/list")
    @ApiOperation("查询商品列表")
    public Result<PageResult<PmsProduct>> list(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "brandId", required = false) Long brandId,
            @RequestParam(value = "productCategoryId", required = false) Long productCategoryId,
            @RequestParam(value = "productSn", required = false) String productSn,
            @RequestParam(value = "publishStatus", required = false) Integer publishStatus,
            @RequestParam(value = "verifyStatus", required = false) Integer verifyStatus,
            @RequestParam(value = "pageNum", defaultValue = "1") Integer pageNum,
            @RequestParam(value = "pageSize", defaultValue = "5") Integer pageSize) {
        PageResult<PmsProduct> list = pmsProductService.list(brandId, keyword, productCategoryId,
                productSn, publishStatus, verifyStatus, pageNum, pageSize);
        return Result.success(list);
    }

    @GetMapping("/simpleList")
    @ApiOperation("查询商品简单列表")
    public Result<List<PmsProduct>> simpleList(@RequestParam(value = "keyword", required = false) String keyword) {
        List<PmsProduct> list = pmsProductService.simpleList(keyword);
        return Result.success(list);
    }

    @PostMapping("/create")
    @ApiOperation("创建商品")
    public Result create(@RequestBody PmsProductParam productParam) {
        pmsProductService.createProduct(productParam);
        return Result.success();
    }

    @PostMapping("/update/deleteStatus")
    @ApiOperation("批量修改删除状态")
    public Result updateDeleteStatus(@RequestBody Map<String, Object> params) {
        List<Long> ids = ((List<Integer>) params.get("ids")).stream().map(Integer::longValue).collect(Collectors.toList());
        Integer deleteStatus = (Integer) params.get("deleteStatus");
        pmsProductService.updateDeleteStatus(ids, deleteStatus);
        return Result.success();
    }

    @PostMapping("/update/newStatus")
    @ApiOperation("批量设为新品")
    public Result updateNewStatus(@RequestParam List<Long> ids, @RequestParam Integer newStatus) {
        pmsProductService.updateNewStatus(ids, newStatus);
        return Result.success();
    }

    @PostMapping("/update/publishStatus")
    @ApiOperation("批量上下架")
    public Result updatePublishStatus(@RequestParam List<Long> ids, @RequestParam Integer publishStatus) {
        pmsProductService.updatePublishStatus(ids, publishStatus);
        return Result.success();
    }

    @PostMapping("/update/recommendStatus")
    @ApiOperation("批量推荐")
    public Result updateRecommendStatus(@RequestParam List<Long> ids, @RequestParam Integer recommendStatus) {
        pmsProductService.updateRecommendStatus(ids, recommendStatus);
        return Result.success();
    }

    @PostMapping("/update/verifyStatus")
    @ApiOperation("批量审核")
    public Result updateVerifyStatus(@RequestParam List<Long> ids, @RequestParam Integer verifyStatus,
                                     @RequestParam String detail) {
        pmsProductService.updateVerifyStatus(ids, verifyStatus, detail);
        return Result.success();
    }

    @GetMapping("/updateInfo/{id}")
    @ApiOperation("获取商品编辑信息")
    public Result<PmsProductResult> getUpdateInfo(@PathVariable Long id) {
        PmsProductResult productResult = pmsProductService.getUpdateInfo(id);
        return Result.success(productResult);
    }

    @PostMapping("/update/{id}")
    @ApiOperation("更新商品")
    public Result update(@PathVariable Long id, @RequestBody PmsProductParam productParam) {
        pmsProductService.updateProduct(id, productParam);
        return Result.success();
    }
}
