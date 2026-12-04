package com.demo.interview;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 面试 demo 后端入口：HTTP API、两条 WebSocket、语音通道与报告生成。
 *
 * <p>只扫描 {@link Mapper} 注解接口，避免把 SpeechChannel 等普通接口误注册为 Mapper。</p>
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
@MapperScan(value = "com.demo.interview", annotationClass = Mapper.class)
public class InterviewApplication {

    public static void main(String[] args) {
        SpringApplication.run(InterviewApplication.class, args);
    }
}
