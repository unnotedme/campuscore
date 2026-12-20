package com.campuscore;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@org.springframework.boot.context.properties.ConfigurationPropertiesScan
public class CampusCoreApplication {
    public static void main(String[] args) {
        SpringApplication.run(CampusCoreApplication.class, args);
    }
}
