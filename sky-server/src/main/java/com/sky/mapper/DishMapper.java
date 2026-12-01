package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.annotation.AutoFill;
import com.sky.dto.DishPageQueryDTO;
import com.sky.entity.Dish;
import com.sky.enumeration.OperationType;
import com.sky.vo.DishItemVO;
import com.sky.vo.DishVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface DishMapper {

    /**
     * 根据分类id查询菜品数量
     * @param categoryId
     * @return
     */
    @Select("select count(id) from dish where category_id = #{categoryId}")
    Integer countByCategoryId(Long categoryId);

    /**
     * 插入菜品数据
     * @param dish
     */
    @AutoFill(value = OperationType.INSERT)
    void insert(Dish dish);


    Page<DishVO> pageQuery(DishPageQueryDTO dishPageQueryDTO);


    @Delete("delete from dish where  id =#{id}")
    void deleteByid(Long id);


    @Select("select * from dish where id = #{id}")
    Dish getById(Long id);

    void deleteByids(List<Long> ids);

    @AutoFill(value = OperationType.UPDATE)
    void update(Dish dish);

    @AutoFill(value = OperationType.UPDATE)
    @Update("update dish set status=#{status}, update_time=#{updateTime}, update_user=#{updateUser} where id = #{id}")
    void startOrStop(Dish dish);

    @Select("select * from dish where category_id=#{categoryId}")
    List<DishVO> getBycategoryId(Integer categoryId);


    List<Dish> list(Dish dish);
}
