package com.sky.service.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.WebSocket.WebSocketServer;
import com.sky.constant.MessageConstant;
import com.sky.context.BaseContext;
import com.sky.dto.*;
import com.sky.entity.*;
import com.sky.exception.AddressBookBusinessException;
import com.sky.exception.OrderBusinessException;
import com.sky.exception.ShoppingCartBusinessException;
import com.sky.mapper.*;
import com.sky.properties.AddressProperties;
import com.sky.result.PageResult;
import com.sky.service.OrderService;
import com.sky.utils.HttpClientUtil;
import com.sky.utils.WeChatPayUtil;
import com.sky.vo.OrderPaymentVO;
import com.sky.vo.OrderStatisticsVO;
import com.sky.vo.OrderSubmitVO;
import com.sky.vo.OrderVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@Slf4j
public class OrderServiceImpl implements OrderService {

    private static final String LOCATION_URL = "https://restapi.amap.com/v3/geocode/geo";
    private static final String DISTANCE_URL = "https://restapi.amap.com/v3/distance";
    private static final float MAX_DELIVERY_DISTANCE = 5000f;

    /** 缓存门店经纬度，避免每次下单都重复调用地理编码接口 */
    private volatile String cachedShopLocation;

    @Autowired
    private OrderMapper orderMapper;

    @Autowired
    private OrderdetailMapper orderdetailMapper;

    @Autowired
    private AddressBookMapper addressBookMapper;

    @Autowired
    private ShoppingCartMapper shoppingCartMapper;

    @Autowired
    private UserMapper userMapper;
    @Autowired
    private WeChatPayUtil  weChatPayUtil;

    @Autowired
    private AddressProperties addressProperties;


    @Autowired
    private WebSocketServer webSocketServer;
    @Override
    @Transactional()
    public OrderSubmitVO submit(OrdersSubmitDTO ordersSubmitDTO) {
        // 处理业务异常： 购物车为空或者地址为空等异常情况

        //处理地址为空时： 根据前端传入的addressId来判断
        Long addressBookId = ordersSubmitDTO.getAddressBookId();
        AddressBook address = addressBookMapper.getById(addressBookId);
        if (address == null) {
            throw new AddressBookBusinessException(MessageConstant.ADDRESS_BOOK_IS_NULL);
        }

        // 购物车为空: 查询当前用户的购物车是否为空
        ShoppingCart shoppingCart = new ShoppingCart();
        shoppingCart.setUserId(BaseContext.getCurrentId());
        List<ShoppingCart> list = shoppingCartMapper.list(shoppingCart);
        if (list == null || list.isEmpty()) {
            throw new ShoppingCartBusinessException(MessageConstant.SHOPPING_CART_IS_NULL);
        }

        // 拼接完整收货地址（省+市+区+详细地址）并校验是否超出5公里配送范围
        String fullAddress = (address.getProvinceName() == null ? "" : address.getProvinceName())
                + (address.getCityName() == null ? "" : address.getCityName())
                + (address.getDistrictName() == null ? "" : address.getDistrictName())
                + (address.getDetail() == null ? "" : address.getDetail());
        checkOutOfRange(fullAddress);

        // 向order表中插入一条数据
        Orders order = new Orders();
        BeanUtils.copyProperties(ordersSubmitDTO, order);
        order.setOrderTime(LocalDateTime.now());
        order.setPayStatus(Orders.UN_PAID);
        order.setNumber(String.valueOf(System.currentTimeMillis()));
        order.setPhone(address.getPhone());
        order.setConsignee(address.getConsignee());
        order.setAddress(fullAddress);
        order.setUserId(BaseContext.getCurrentId());
        order.setStatus(Orders.PENDING_PAYMENT);
        orderMapper.insert(order);


        // 向order detail表里插入多行数据
        ArrayList<OrderDetail> orderDetails = new ArrayList<>();
        for (ShoppingCart cart : list) {
        OrderDetail orderDetail = new OrderDetail();
        BeanUtils.copyProperties(cart, orderDetail);
        orderDetail.setOrderId(order.getId());
        orderDetails.add(orderDetail);
    }
        orderdetailMapper.insertBatch(orderDetails);


        // 清空用户的购物车
        shoppingCartMapper.deleteByUserId(BaseContext.getCurrentId());

        // 返回封装的Vo给前端
        return OrderSubmitVO.builder().id(order.getId())
                .orderAmount(order.getAmount())
                .orderNumber(order.getNumber())
                .orderTime(order.getOrderTime())
                .build();
    }

    /**
     * 订单支付
     *
     * @param ordersPaymentDTO
     * @return
     */
    @Transactional
    public OrderPaymentVO payment(OrdersPaymentDTO ordersPaymentDTO) throws Exception {
        // 当前登录用户id
        Long userId = BaseContext.getCurrentId();
        User user = userMapper.getById(userId);

        // ==================== 本地模拟支付（无微信商户号时使用） ====================
        Orders ordersDB = orderMapper.getByNumber(ordersPaymentDTO.getOrderNumber());
        if (ordersDB == null || !userId.equals(ordersDB.getUserId())) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        if (Orders.PAID.equals(ordersDB.getPayStatus())) {
            throw new OrderBusinessException("该订单已支付");
        }
        if (!Orders.PENDING_PAYMENT.equals(ordersDB.getStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }

        // 跳过微信支付统一下单，直接模拟支付成功并更新订单状态
        log.info("本地模拟微信支付成功，用户openid：{}，订单号：{}", user != null ? user.getOpenid() : null, ordersPaymentDTO.getOrderNumber());
        paySuccess(ordersPaymentDTO.getOrderNumber());

        return new OrderPaymentVO();

        /*
        // ==================== 真实微信支付（具备商户号、证书与公网回调后恢复） ====================
        // 调用微信支付接口，生成预支付交易单
        JSONObject jsonObject = weChatPayUtil.pay(
                ordersPaymentDTO.getOrderNumber(), //商户订单号
                new BigDecimal("0.01"), //支付金额，单位 元（生产环境应改为订单实际金额）
                "苍穹外卖订单", //商品描述
                user.getOpenid() //微信用户的openid
        );

        if (jsonObject.getString("code") != null && jsonObject.getString("code").equals("ORDERPAID")) {
            throw new OrderBusinessException("该订单已支付");
        }

        OrderPaymentVO vo = jsonObject.toJavaObject(OrderPaymentVO.class);
        vo.setPackageStr(jsonObject.getString("package"));

        return vo;
        */
    }

    /**
     * 支付成功，修改订单状态
     *
     * @param outTradeNo
     */
    public void paySuccess(String outTradeNo) {

        // 根据订单号查询订单
        Orders ordersDB = orderMapper.getByNumber(outTradeNo);
        if (ordersDB == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }

        // 根据订单id更新订单的状态、支付方式、支付状态、结账时间
        Orders orders = Orders.builder()
                .id(ordersDB.getId())
                .status(Orders.TO_BE_CONFIRMED)
                .payStatus(Orders.PAID)
                .checkoutTime(LocalDateTime.now())
                .build();

        orderMapper.update(orders);

        //通过websocket向客户端浏览器推送信息 type orderId content
        Map map = new HashMap();
        map.put("type",1); //1表示来电提醒 2表示客户催单
        map.put("orderId",ordersDB.getId());
        map.put("content","订单号："+outTradeNo);

        String jsonString = JSON.toJSONString(map);
        webSocketServer.sendToAllClient(jsonString);
    }

    @Override
    public OrderVO queryById(Long id) {
        Orders order = orderMapper.getbyid(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        OrderVO orderVO = new OrderVO();
        BeanUtils.copyProperties(order, orderVO);

        List<OrderDetail> orderDetails = orderdetailMapper.getByOrderId(id);
        orderVO.setOrderDetailList(orderDetails);
        return orderVO;
    }


    /**
     * PageResult里的record数组元素类型应该为OrderVO
     * OrderVO里的LIst应该再去orderdetail里根据orderId读出来
     * @param ordersPageQueryDTO
     * @return
     */
    @Override
    public PageResult pagequery(OrdersPageQueryDTO ordersPageQueryDTO) {
        PageHelper.startPage(ordersPageQueryDTO.getPage(),ordersPageQueryDTO.getPageSize());

        //使得该用户只能访问其自己的订单
        ordersPageQueryDTO.setUserId(BaseContext.getCurrentId());

        Page<Orders> page = orderMapper.pagequery(ordersPageQueryDTO);

        //开始根据每个Orders分别封装其对应的OrderVO
        ArrayList<OrderVO> records = new ArrayList<>();

        //循环逻辑是 要封装一个list，且其元素为OrderVO 现在遍历的orders可以直接Bean_utils拷贝过去
        // 对于OrderVO的detail_list项 则再去查detail表
        for (Orders orders : page.getResult()) {
            Long  orderId = orders.getId();
            List<OrderDetail> orderDetails = orderdetailMapper.getByOrderId(orderId);
            OrderVO orderVO = new OrderVO();
            BeanUtils.copyProperties(orders, orderVO);
            orderVO.setOrderDetailList(orderDetails);
            records.add(orderVO);
        }
        // 最后返回PageResult对象 提供total长度和records数组 实现完毕
        return new PageResult(page.getTotal(),records);
    }

    @Override
    public void cancel(Long id) {
        // 先判断订单是否存在且属于当前用户，避免越权取消
        Orders ordersDB = orderMapper.getbyid(id);
        if (ordersDB == null || !BaseContext.getCurrentId().equals(ordersDB.getUserId())) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }

        // 订单状态 1待付款 2待接单 3已接单 4派送中 5已完成 6已取消
        // 仅待付款(1)和待接单(2)允许用户直接取消，已接单及以上需联系商家
        if (ordersDB.getStatus() == null || ordersDB.getStatus() > 2) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }

        // 新建对象做局部更新，只更新需要修改的字段
        Orders orders = new Orders();
        orders.setId(ordersDB.getId());

        // 待接单(已支付)状态下取消，需要将支付状态改为退款（无微信商户号时本地模拟）
        if (Orders.TO_BE_CONFIRMED.equals(ordersDB.getStatus())) {
            orders.setPayStatus(Orders.REFUND);
        }

        orders.setStatus(Orders.CANCELLED);
        orders.setCancelReason("用户取消");
        orders.setCancelTime(LocalDateTime.now());

        orderMapper.update(orders);
    }

    /**
     * 再来一单：将原订单中的商品重新加入当前用户的购物车
     *
     * @param id
     */
    @Override
    @Transactional
    public void repetition(Long id) {
        // 1. 校验订单存在且属于当前用户
        Long userId = BaseContext.getCurrentId();
        Orders ordersDB = orderMapper.getbyid(id);
        if (ordersDB == null || !userId.equals(ordersDB.getUserId())) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }

        // 2. 查询原订单明细
        List<OrderDetail> orderDetails = orderdetailMapper.getByOrderId(id);
        if (orderDetails == null || orderDetails.isEmpty()) {
            return;
        }

        // 3. 查询当前用户已有购物车，避免重复插入同款商品
        ShoppingCart query = ShoppingCart.builder().userId(userId).build();
        List<ShoppingCart> existingCarts = shoppingCartMapper.list(query);

        List<ShoppingCart> toInsert = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        for (OrderDetail orderDetail : orderDetails) {
            // 按 dishId + setmealId + dishFlavor 精确匹配购物车中是否已有同款商品
            ShoppingCart matched = null;
            if (existingCarts != null) {
                for (ShoppingCart cart : existingCarts) {
                    if (Objects.equals(cart.getDishId(), orderDetail.getDishId())
                            && Objects.equals(cart.getSetmealId(), orderDetail.getSetmealId())
                            && Objects.equals(cart.getDishFlavor(), orderDetail.getDishFlavor())) {
                        matched = cart;
                        break;
                    }
                }
            }

            if (matched != null) {
                // 购物车已有同款：累加数量
                matched.setNumber(matched.getNumber() + orderDetail.getNumber());
                shoppingCartMapper.updateNumber(matched);
            } else {
                // 购物车没有：构造新记录，待统一批量插入
                ShoppingCart shoppingCart = new ShoppingCart();
                BeanUtils.copyProperties(orderDetail, shoppingCart, "id");
                shoppingCart.setUserId(userId);
                shoppingCart.setCreateTime(now);
                toInsert.add(shoppingCart);
            }
        }

        // 4. 批量插入新增的购物车记录
        if (!toInsert.isEmpty()) {
            shoppingCartMapper.insertBatch(toInsert);
        }
    }

    /**
     * 管理端条件搜索订单
     *
     * @param ordersPageQueryDTO
     * @return
     */
    @Override
    public PageResult conditionSearch(OrdersPageQueryDTO ordersPageQueryDTO) {
        PageHelper.startPage(ordersPageQueryDTO.getPage(), ordersPageQueryDTO.getPageSize());

        Page<Orders> page = orderMapper.pagequery(ordersPageQueryDTO);

        List<OrderVO> records = new ArrayList<>();
        if (page != null && page.getTotal() > 0) {
            for (Orders orders : page.getResult()) {
                OrderVO orderVO = new OrderVO();
                BeanUtils.copyProperties(orders, orderVO);

                // 为每个订单拼接菜品信息字符串，格式如：宫保鸡丁*2; 米饭*1;
                List<OrderDetail> orderDetails = orderdetailMapper.getByOrderId(orders.getId());
                if (orderDetails != null && !orderDetails.isEmpty()) {
                    StringBuilder orderDishes = new StringBuilder();
                    for (OrderDetail orderDetail : orderDetails) {
                        orderDishes.append(orderDetail.getName())
                                .append("*")
                                .append(orderDetail.getNumber())
                                .append("; ");
                    }
                    orderVO.setOrderDishes(orderDishes.toString());
                }

                records.add(orderVO);
            }
        }

        return new PageResult(page == null ? 0L : page.getTotal(), records);
    }

    @Override
    public OrderStatisticsVO statistics() {
        Integer confirmed = orderMapper.countByStatus(Orders.CONFIRMED);
        Integer delivery = orderMapper.countByStatus(Orders.DELIVERY_IN_PROGRESS);
        Integer unconfirmed = orderMapper.countByStatus(Orders.TO_BE_CONFIRMED);

        OrderStatisticsVO orderStatisticsVO = new OrderStatisticsVO();
        orderStatisticsVO.setConfirmed(confirmed);
        orderStatisticsVO.setToBeConfirmed(unconfirmed);
        orderStatisticsVO.setDeliveryInProgress(delivery);

        return orderStatisticsVO;
    }

    @Override
    public void confirm(OrdersConfirmDTO ordersConfirmDTO) {
        Orders ordersDB = orderMapper.getbyid(ordersConfirmDTO.getId());
        if (ordersDB == null || !Orders.TO_BE_CONFIRMED.equals(ordersDB.getStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }

        Orders order = Orders.builder()
                .id(ordersConfirmDTO.getId())
                .status(Orders.CONFIRMED)
                .build();
        orderMapper.update(order);
    }

    @Override
    public void reject(OrdersRejectionDTO ordersRejectionDTO) {
        // 1. 查询订单并校验：只有存在且处于待接单(2)状态才能拒单
        Orders ordersDB = orderMapper.getbyid(ordersRejectionDTO.getId());
        if (ordersDB == null || !Orders.TO_BE_CONFIRMED.equals(ordersDB.getStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }

        // 2. 封装更新对象
        Orders orders = new Orders();
        BeanUtils.copyProperties(ordersRejectionDTO, orders);
        orders.setStatus(Orders.CANCELLED);
        orders.setCancelTime(LocalDateTime.now());

        // 3. 如果用户已支付，需要退款（本地模拟，直接改支付状态）
        if (Orders.PAID.equals(ordersDB.getPayStatus())) {
            orders.setPayStatus(Orders.REFUND);
        }

        orderMapper.update(orders);
    }

    @Override
    public void cancelAdmin(OrdersCancelDTO ordersCancelDTO) {
        // 1. 校验订单存在且未取消
        Orders orderDB = orderMapper.getbyid(ordersCancelDTO.getId());
        if (orderDB == null || Orders.CANCELLED.equals(orderDB.getStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }

        // 2. 复制相关属性到Orders对象用于后续update操作
        Orders orders = new Orders();
        BeanUtils.copyProperties(ordersCancelDTO, orders);
        orders.setStatus(Orders.CANCELLED);
        orders.setCancelTime(LocalDateTime.now());

        // 3. 如果用户已经支付则为其退款，更新支付状态
        if (Orders.PAID.equals(orderDB.getPayStatus())) {
            orders.setPayStatus(Orders.REFUND);
        }

        // 4. 更新Orders表相关数据
        orderMapper.update(orders);
    }

    @Override
    public void delivery(Long id) {
        // 1. 判断订单状态是否为已接单
        Orders orderDB = orderMapper.getbyid(id);
        if (orderDB == null || !Orders.CONFIRMED.equals(orderDB.getStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }

        // 2. 封装Orders并更新为派送中
        Orders orders = new Orders();
        orders.setId(id);
        orders.setStatus(Orders.DELIVERY_IN_PROGRESS);

        orderMapper.update(orders);
    }

    @Override
    public void complete(Long id) {
        // 1. 仅允许完成派送中的订单
        Orders orderDB = orderMapper.getbyid(id);
        if (orderDB == null || !Orders.DELIVERY_IN_PROGRESS.equals(orderDB.getStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }

        // 2. 更新订单状态为已完成并记录送达时间
        Orders orders = new Orders();
        orders.setId(id);
        orders.setStatus(Orders.COMPLETED);
        orders.setDeliveryTime(LocalDateTime.now());

        orderMapper.update(orders);
    }

    /**
     * 校验用户收货地址是否超出配送范围（5公里内）
     *
     * @param userAddress 完整收货地址（含省市区）
     */
    private void checkOutOfRange(String userAddress) {
        if (cachedShopLocation == null) {
            cachedShopLocation = getLocation(addressProperties.getAddress());
        }
        String userLocation = getLocation(userAddress);
        float distance = getDistance(cachedShopLocation, userLocation);
        if (distance > MAX_DELIVERY_DISTANCE) {
            throw new OrderBusinessException(MessageConstant.DISTANCE_FAR);
        }
    }

    /**
     * 调用高德地理编码接口，将文本地址解析为经纬度（"经度,纬度"）
     *
     * @param addressName
     * @return
     */
    private String getLocation(String addressName) {
        Map<String, String> map = new HashMap<>();
        map.put("key", addressProperties.getKey());
        map.put("address", addressName);
        map.put("output", "JSON");

        String json = HttpClientUtil.doGet(LOCATION_URL, map);
        JSONObject jsonObject = JSON.parseObject(json);
        if (jsonObject == null || !"1".equals(jsonObject.getString("status"))) {
            log.warn("高德地理编码失败，address={}，响应={}", addressName, json);
            throw new OrderBusinessException("地址解析失败");
        }

        JSONArray geocodes = jsonObject.getJSONArray("geocodes");
        if (geocodes == null || geocodes.isEmpty()) {
            log.warn("高德地理编码无匹配结果，address={}", addressName);
            throw new OrderBusinessException("地址解析失败");
        }

        String location = geocodes.getJSONObject(0).getString("location");
        if (location == null || location.trim().isEmpty()) {
            throw new OrderBusinessException("地址解析失败");
        }
        return location;
    }

    /**
     * 调用高德距离测量接口，计算门店到收货地址的驾车距离（单位：米）
     *
     * @param shopLocation 门店经纬度
     * @param userLocation 用户收货地址经纬度
     * @return
     */
    private float getDistance(String shopLocation, String userLocation) {
        Map<String, String> map = new HashMap<>();
        map.put("key", addressProperties.getKey());
        map.put("origins", shopLocation);
        map.put("destination", userLocation);
        // 1：驾车导航距离（0为直线距离，3为步行距离且仅支持5km内）
        map.put("type", "1");

        String json = HttpClientUtil.doGet(DISTANCE_URL, map);
        JSONObject jsonObject = JSON.parseObject(json);
        if (jsonObject == null || !"1".equals(jsonObject.getString("status"))) {
            log.warn("高德距离计算失败，origins={}，destination={}，响应={}", shopLocation, userLocation, json);
            throw new OrderBusinessException("距离计算失败");
        }

        JSONArray results = jsonObject.getJSONArray("results");
        if (results == null || results.isEmpty()) {
            throw new OrderBusinessException("距离计算失败");
        }

        String distance = results.getJSONObject(0).getString("distance");
        if (distance == null || distance.trim().isEmpty()) {
            throw new OrderBusinessException("距离计算失败");
        }
        return Float.parseFloat(distance);
    }

    @Override
    public void reminder(Long id) {
        // 1. 查询订单并校验存在且属于当前用户
        Orders orderDB = orderMapper.getbyid(id);
        if (orderDB == null || !BaseContext.getCurrentId().equals(orderDB.getUserId())) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }

        // 2. 通过 WebSocket 向管理端推送催单提醒（type: 1来单提醒 2客户催单）
        Map<String, Object> map = new HashMap<>();
        map.put("type", 2);
        map.put("orderId", orderDB.getId());
        map.put("content", "订单号：" + orderDB.getNumber());

        String jsonString = JSON.toJSONString(map);
        webSocketServer.sendToAllClient(jsonString);
    }
}
