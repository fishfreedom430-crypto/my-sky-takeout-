package com.sky.task;


import com.sky.entity.Orders;
import com.sky.mapper.OrderMapper;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@Slf4j
public class OrderTask {
    @Autowired
    private OrderMapper orderMapper;

    @Scheduled(cron = "0 0/1 * * * ?")
    //每分钟检查是否存在超时未支付订单
    public void processTimeOutOrder(){
        log.info("定时处理超时订单");

        //check数据库里是否有未支付且存在时间超过15min的订单


        List<Orders> ordersList = orderMapper.getbyStatusandOrderTime(Orders.PENDING_PAYMENT, LocalDateTime.now().plusMinutes(-15));

        if(ordersList!=null&& !ordersList.isEmpty()){
            for(Orders orders:ordersList){
                orders.setStatus(Orders.CANCELLED);
                orders.setCancelReason("超过十五分钟未支付，自动取消");
                orders.setCancelTime(LocalDateTime.now());
                orderMapper.update(orders);
            }
        }
    }

    @Scheduled(cron = "0 0 1 * * ?")
    //处理已送达一直未点完成订单的情况 每天凌晨一点检查一遍
    public void processDeliveryOrder(){
        log.info("定时处理前一天未点完成的订单");

        //check数据库里是否存在前一天的且还在派送中的订单
        List<Orders> ordersList = orderMapper.getbyStatusandOrderTime(Orders.DELIVERY_IN_PROGRESS, LocalDateTime.now().plusMinutes(-60));

        if(ordersList!=null&& !ordersList.isEmpty()){
            for(Orders orders:ordersList){
                orders.setStatus(Orders.COMPLETED);
                orders.setDeliveryTime(LocalDateTime.now());
                orderMapper.update(orders);
            }
        }

    }

}
