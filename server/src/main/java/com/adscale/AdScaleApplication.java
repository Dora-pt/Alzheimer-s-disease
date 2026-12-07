package com.adscale;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 老年痴呆症量表输入系统 —— 后端启动类
 */
@SpringBootApplication
@MapperScan("com.adscale.mapper")
public class AdScaleApplication {

    public static void main(String[] args) {
        SpringApplication.run(AdScaleApplication.class, args);
    }
}
