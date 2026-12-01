package com.sky.service;

import com.sky.dto.DishDTO;
import com.sky.dto.DishPageQueryDTO;
import com.sky.entity.Dish;
import com.sky.result.PageResult;
import com.sky.vo.DishItemVO;
import com.sky.vo.DishVO;

import java.util.List;

public interface DishService {

    void saveWithflavor(DishDTO dishDTO);

    PageResult pageQuery(DishPageQueryDTO dishPageQueryDTO);

    void deleteBatch(List<Long> ids);

    DishVO getByidwithflavor(Long id);

    void update(DishDTO dishDTO);

    void startOrStop(Long id , Integer status);

    List<DishVO> queryBycategoryId(Integer categoryid);

    List<DishVO> listWithFlavor(Dish dish);
}
