package com.sky.controller.admin;


import com.sky.dto.DishDTO;
import com.sky.dto.DishPageQueryDTO;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.DishService;
import com.sky.vo.DishItemVO;
import com.sky.vo.DishVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("admin/dish")
@Api(tags = "菜品接口")
@Slf4j
public class DishController {


    @Autowired
    private DishService dishService;

    @Autowired
    private RedisTemplate redisTemplate;

    @ApiOperation("新增菜品")
    @PostMapping()
    public Result save(@RequestBody DishDTO dishDTO){
        log.info("新增菜品参数为： {}",dishDTO);

        // 删除对应dish所属类的redis 缓存
        String Key = "dish_" +dishDTO.getCategoryId();
        ClearCache(Key);

        dishService.saveWithflavor(dishDTO);
        return Result.success();
    }

    @GetMapping("/page")
    @ApiOperation("分页查询")
    public Result<PageResult> pageQuery(DishPageQueryDTO dishPageQueryDTO){
        log.info("分页查询参数为： {}",dishPageQueryDTO);
        PageResult pageResult = dishService.pageQuery(dishPageQueryDTO);
        return Result.success(pageResult);
    }

    @DeleteMapping()
    @ApiOperation("删除菜品")
    public Result delete(@RequestParam List<Long> ids){
        log.info("删除菜品： {}",ids);


        ClearCache("dish_*");

        dishService.deleteBatch(ids);
        return Result.success();
    }

    @GetMapping("/{id}")
    @ApiOperation("查询菜品id")
    public Result<DishVO> getById(@PathVariable Long id){
        log.info("查询菜品id :{}",id);
        DishVO dishVO = dishService.getByidwithflavor(id);
        return Result.success(dishVO);
    }

    @PutMapping()
    @ApiOperation("修改菜品")
    public Result update(@RequestBody DishDTO dishDTO){
        log.info("修改菜品： {}",dishDTO);

        ClearCache("dish_*");

        dishService.update(dishDTO);
        return Result.success();
    }

    @PostMapping("status/{status}")
    @ApiOperation("更新菜品售卖状态")
    public Result startOrStop(@PathVariable("status") Integer status, Long id){
        log.info("更新状态为：{}",status);

        ClearCache("dish_*");

        dishService.startOrStop(id,status);
        return Result.success();
    }

    @GetMapping("/list")
    @ApiOperation("根据分类查菜品")
    public Result<List<DishVO>> queryBycategoryId(@RequestParam Integer categoryId){
        log.info("查询菜品");
        List<DishVO> dishVos= dishService.queryBycategoryId(categoryId);
        return Result.success(dishVos);
    }

    private void ClearCache(String pattern){
        Set keys = redisTemplate.keys(pattern);
        redisTemplate.delete(keys);
    }
}
