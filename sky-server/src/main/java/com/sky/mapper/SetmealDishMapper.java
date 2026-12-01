package com.sky.mapper;

import com.sky.entity.SetmealDish;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SetmealDishMapper {

    List<Long> getSetmealidsByDishIds(List<Long> ids);

    void insertBatch(List<SetmealDish> setmealDishes);

    void deletebatch(List<Long> setmealids);

    @Delete("delete from setmeal_dish where setmeal_id=#{id}")
    void deletebyid(Long id);
}
