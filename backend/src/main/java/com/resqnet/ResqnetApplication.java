package com.resqnet;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@EnableJpaRepositories(considerNestedRepositories = true) // repositories are grouped in domain/Repositories.java
public class ResqnetApplication {
    public static void main(String[] args) {
        SpringApplication.run(ResqnetApplication.class, args);
    }
}
