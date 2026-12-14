package cn.merchant.admin.adapter.web;

import cn.merchant.common.domain.BusinessException;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class AdminErrors {
    @ExceptionHandler(BusinessException.class)
    ResponseEntity<Map<String, String>> business(BusinessException error) {
        return ResponseEntity.status(error.status()).body(Map.of("message", error.getMessage()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> reason(ResponseStatusException error) {
        String message = error.getReason() == null ? "请求未能完成" : error.getReason();
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", message));
    }
}
