package com.barbellic;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class BarbellicApplication {

    public static void main(String[] args) {
        SpringApplication.run(BarbellicApplication.class, args);
    }

}
