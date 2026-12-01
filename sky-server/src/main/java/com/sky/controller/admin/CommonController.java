package com.sky.controller.admin;


import com.sky.result.Result;
import com.sky.utils.AliOssUtil;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

@RestController
@RequestMapping("admin/common")
@Api(tags = "通用接口")
@Slf4j
public class CommonController {

    @Autowired
    private AliOssUtil aliOssUtil;


    /**
     * 编写思路
     * 1. 创建 AliOssProperties，通过 @Component 交给 Spring 管理，
     *    通过 @ConfigurationProperties 绑定 YAML 中的 OSS 配置。
     *
     * 2. 编写 AliOssUtil 工具类，提供 upload 方法，
     *    接收文件的字节数组和文件名，上传到 OSS 后返回访问 URL。
     *
     * 3. 编写 OssConfiguration 配置类，定义 @Bean 方法。
     *    Spring 自动传入 AliOssProperties，
     *    方法读取配置值，创建并返回 AliOssUtil，交给容器管理。
     *
     * 4. Controller 通过 @Autowired 注入 AliOssUtil。
     *    收到上传请求后，生成 UUID + 原文件后缀的文件名，
     *    调用 upload(file.getBytes(), fileName)，将返回的 URL 返回前端。
     */
    @PostMapping("/upload")
    @ApiOperation("文件上传")
    public Result<String> upload(MultipartFile file) throws IOException {

        log.info("文件上传：{}",file);

        try {
            String OriginFilename = file.getOriginalFilename();

            assert OriginFilename != null;
            String suffix = OriginFilename.substring(OriginFilename.lastIndexOf("."));
            String fileName = UUID.randomUUID().toString() +suffix;

            String filePath = aliOssUtil.upload(file.getBytes(), fileName);

            return Result.success(filePath);
        } catch (IOException e) {
            log.error("文件上传失败");
        }

        return Result.error("上传失败");
    }
}
