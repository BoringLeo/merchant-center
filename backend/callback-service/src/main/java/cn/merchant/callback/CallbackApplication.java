package cn.merchant.callback;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = "cn.merchant")
@EnableScheduling
public class CallbackApplication {
    public static void main(String[] args) {
        SpringApplication.run(CallbackApplication.class, args);
    }
}
