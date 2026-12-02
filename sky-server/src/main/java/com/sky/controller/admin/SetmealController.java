package com.sky.controller.admin;


import com.sky.dto.SetmealDTO;
import com.sky.dto.SetmealPageQueryDTO;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.SetmealService;
import com.sky.vo.SetmealVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RequestMapping("admin/setmeal")
@RestController
@Api(tags = "套餐接口")
@Slf4j
public class SetmealController {

    @Autowired
    private SetmealService setmealService;

    @PostMapping()
    @ApiOperation("新增套餐")
    @CacheEvict(value = "setMealCache",key = "#setmealDTO.categoryId")
    public Result Savewithdishs(@RequestBody SetmealDTO setmealDTO){
        log.info("新增套餐为： {}",setmealDTO);
        setmealService.savewithdishs(setmealDTO);
        return Result.success();
    }

    @GetMapping("/page")
    @ApiOperation("查询套餐")
    public Result<PageResult> pageQuery(SetmealPageQueryDTO setmealPageQueryDTO){
        log.info("套餐分页查询：{}",setmealPageQueryDTO);
         PageResult page = setmealService.pageQuery(setmealPageQueryDTO);
        return Result.success(page);
    }

    @CacheEvict(value = "setMealCache",allEntries = true)
    @DeleteMapping()
    @ApiOperation("删除套餐")
    public Result delete(@RequestParam List<Long> ids){
        log.info("删除套餐： {}",ids);
        setmealService.deleteBatch(ids);
        return Result.success();
    }

    @GetMapping("/{id}")
    @ApiOperation("查询套餐")
    public Result<SetmealVO> queryByid(@PathVariable Long id){
        log.info("查询id为：{}",id);
        SetmealVO setmealVO = setmealService.queryById(id);
        return Result.success(setmealVO);
    }

    @CacheEvict(value = "setMealCache",allEntries = true)
    @PutMapping()
    @ApiOperation("修改菜品")
    public Result update(@RequestBody SetmealDTO setmealDTO){
        log.info("修改为： {}",setmealDTO);
        setmealService.update(setmealDTO);
        return Result.success();
    }

    @CacheEvict(value = "setMealCache",allEntries = true)
    @PostMapping("status/{status}")
    public Result startOrStop(@PathVariable Integer status ,@RequestParam Long id){
            log.info("修改售卖状态为：{}",status);
            setmealService.startOrStop(id,status);
            return Result.success();
    }
}
