package com.stocklock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class StockLockApplication {

    public static void main(String[] args) {
        SpringApplication.run(StockLockApplication.class, args);
    }
}
