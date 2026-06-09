package org.example.mall_tiny01.controller;

import io.swagger.annotations.ApiOperation;
import org.example.mall_tiny01.component.UserContext;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.mbg.mapper.UmsMemberMapper;
import org.example.mall_tiny01.mbg.model.UmsMember;
import org.example.mall_tiny01.mbg.model.UmsMemberReceiveAddress;
import org.example.mall_tiny01.service.impl.AddressRedisService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/member/address")
public class MemberReceiveAddressController {
    @Autowired
    private AddressRedisService addressRedisService;

    @Autowired
    private UmsMemberMapper memberMapper;

    @PostMapping("/add")
    @ApiOperation("添加收货地址")
    public Result add(@RequestBody UmsMemberReceiveAddress address) {
        String username = UserContext.getUsername();
        UmsMember member = memberMapper.selectByUsername(username);
        if (member != null) {
            address.setMemberId(member.getId());
        }
        Long id = addressRedisService.add(address);
        return Result.success(id);
    }

    @PostMapping("/delete/{id}")
    @ApiOperation("删除收货地址")
    public Result delete(@PathVariable Long id) {
        addressRedisService.delete(id);
        return Result.success("删除成功");
    }

    @GetMapping("/list")
    @ApiOperation("获取所有收货地址")
    public Result<List<UmsMemberReceiveAddress>> list(@RequestParam(required = false) Long memberId) {
        if (memberId == null) {
            String username = UserContext.getUsername();
            UmsMember member = memberMapper.selectByUsername(username);
            if (member != null) {
                memberId = member.getId();
            }
        }
        List<UmsMemberReceiveAddress> list = null;
        if (memberId != null) {
            list = addressRedisService.list(memberId);
        }
        return Result.success(list);
    }

    @PostMapping("/update/{id}")
    @ApiOperation("修改收货地址")
    public Result update(@PathVariable Long id, @RequestBody UmsMemberReceiveAddress address) {
        addressRedisService.delete(id);
        Long newId = addressRedisService.add(address);
        return Result.success(newId);
    }

    @GetMapping("/{id}")
    @ApiOperation("获取收货地址详情")
    public Result<UmsMemberReceiveAddress> getDetail(@PathVariable Long id) {
        UmsMemberReceiveAddress address = addressRedisService.getDetail(id);
        return Result.success(address);
    }
}
