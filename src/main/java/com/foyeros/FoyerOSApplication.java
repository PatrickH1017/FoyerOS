package com.foyeros;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point. @SpringBootApplication turns on automatic configuration and makes Spring
 * find every component (controllers, services) in this package and the ones below it.
 */
@SpringBootApplication
public class FoyerOSApplication {

    public static void main(String[] args) {
        SpringApplication.run(FoyerOSApplication.class, args);
    }
}
