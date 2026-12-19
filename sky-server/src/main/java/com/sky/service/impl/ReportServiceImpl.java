package com.sky.service.impl;

import com.sky.dto.GoodsSalesDTO;
import com.sky.entity.Orders;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.UserMapper;
import com.sky.service.ReportService;
import com.sky.vo.OrderReportVO;
import com.sky.vo.SalesTop10ReportVO;
import com.sky.vo.TurnoverReportVO;
import com.sky.vo.UserReportVO;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class ReportServiceImpl implements ReportService {
    @Autowired
    private OrderMapper orderMapper;

    @Autowired
    private UserMapper userMapper;

    /**
     * 得到turnoverVO的具体service实现
     * @param begin
     * @param end
     * @return
     */
    @Override
    public TurnoverReportVO getTurnoverStatistic(LocalDate begin, LocalDate end) {
        // 1. 封装 dateList（存放从 begin 到 end 每天的日期）
        List<LocalDate> dateList = new ArrayList<>();
        if (begin != null && end != null) {
            LocalDate current = begin;
            while (!current.isAfter(end)) {
                dateList.add(current);
                current = current.plusDays(1);
            }
        }

        // 2. 封装 turnoverList（统计每天已完成订单的营业额）
        List<Double> turnoverList = new ArrayList<>();
        for (LocalDate date : dateList) {
            LocalDateTime beginTime = LocalDateTime.of(date, LocalTime.MIN);
            LocalDateTime endTime = LocalDateTime.of(date, LocalTime.MAX);

            Map<String, Object> map = new HashMap<>();
            map.put("begin", beginTime);
            map.put("end", endTime);
            map.put("status", Orders.COMPLETED);
            Double turnover = orderMapper.sumByMap(map);
            //处理营业额为空时的情况
            turnover = turnover == null ? 0.0 : turnover;
            turnoverList.add(turnover);
        }

        return TurnoverReportVO.builder()
                .dateList(StringUtils.join(dateList, ","))
                .turnoverList(StringUtils.join(turnoverList, ","))
                .build();
    }

    @Override
    public UserReportVO getUserStatistic(LocalDate begin, LocalDate end) {
        // 1. 封装日期列表
        List<LocalDate> dateList = new ArrayList<>();
        if (begin != null && end != null) {
            LocalDate current = begin;
            while (!current.isAfter(end)) {
                dateList.add(current);
                current = current.plusDays(1);
            }
        }
        String dateListString = StringUtils.join(dateList, ",");

        List<Integer> totalUserList = new ArrayList<>();
        List<Integer> addUserList = new ArrayList<>();
        for (LocalDate date : dateList) {
            LocalDateTime beginTime = LocalDateTime.of(date, LocalTime.MIN);
            LocalDateTime endTime = LocalDateTime.of(date, LocalTime.MAX);
            Map<String, Object> map = new HashMap<>();
            // 只传 end：统计截至当天 23:59:59 的总用户数
            map.put("end", endTime);
            Integer totalUser = userMapper.countByMap(map);
            // 追加 begin：统计当天新增用户数
            map.put("begin", beginTime);
            Integer addUser = userMapper.countByMap(map);
            totalUserList.add(totalUser == null ? 0 : totalUser);
            addUserList.add(addUser == null ? 0 : addUser);
        }

        return UserReportVO.builder()
                .dateList(dateListString)
                .newUserList(StringUtils.join(addUserList, ","))
                .totalUserList(StringUtils.join(totalUserList, ","))
                .build();
    }

    @Override
    public OrderReportVO getOrderStatistic(LocalDate begin, LocalDate end) {
        // 1. 封装日期列表
        List<LocalDate> dateList = new ArrayList<>();
        if (begin != null && end != null) {
            LocalDate current = begin;
            while (!current.isAfter(end)) {
                dateList.add(current);
                current = current.plusDays(1);
            }
        }
        String dateListString = StringUtils.join(dateList, ",");

        List<Integer> totalOrderCountList = new ArrayList<>();
        List<Integer> validOrderCountList = new ArrayList<>();

        for (LocalDate date : dateList) {
            LocalDateTime beginTime = LocalDateTime.of(date, LocalTime.MIN);
            LocalDateTime endTime = LocalDateTime.of(date, LocalTime.MAX);

            Integer total = getOrderCount(beginTime, endTime, null);
            Integer valid = getOrderCount(beginTime, endTime, Orders.COMPLETED);

            totalOrderCountList.add(total == null ? 0 : total);
            validOrderCountList.add(valid == null ? 0 : valid);
        }

        Integer totalOrderCount = totalOrderCountList.stream().reduce(0, Integer::sum);
        Integer validOrderCount = validOrderCountList.stream().reduce(0, Integer::sum);

        Double orderCompletionRate = 0.0;
        if (totalOrderCount != 0) {
            orderCompletionRate = validOrderCount * 1.0 / totalOrderCount;
        }

        return OrderReportVO.builder()
                .dateList(dateListString)
                .validOrderCountList(StringUtils.join(validOrderCountList, ","))
                .orderCountList(StringUtils.join(totalOrderCountList, ","))
                .totalOrderCount(totalOrderCount)
                .validOrderCount(validOrderCount)
                .orderCompletionRate(orderCompletionRate)
                .build();
    }

    private Integer getOrderCount(LocalDateTime beginTime, LocalDateTime endTime, Integer status) {
        Map<String, Object> map = new HashMap<>();
        map.put("begin", beginTime);
        map.put("end", endTime);
        map.put("status", status);

        return orderMapper.countByMap(map);
    }

    @Override
    public SalesTop10ReportVO getsaleTop10(LocalDate begin, LocalDate end) {
        LocalDateTime beginTime = LocalDateTime.of(begin, LocalTime.MIN);
        LocalDateTime endTime = LocalDateTime.of(end, LocalTime.MAX);

        List<GoodsSalesDTO> salesTop10 = orderMapper.getSalesTop10(beginTime, endTime);

        List<String> names = salesTop10.stream().map(GoodsSalesDTO::getName).collect(Collectors.toList());
        String namelist = StringUtils.join(names, ",");

        List<Integer> numbers = salesTop10.stream().map(GoodsSalesDTO::getNumber).collect(Collectors.toList());
        String numberlist = StringUtils.join(numbers, ",");

        return SalesTop10ReportVO
                .builder()
                .nameList(namelist)
                .numberList(numberlist)
                .build();
    }
}
