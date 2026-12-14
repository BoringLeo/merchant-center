package cn.merchant.admin;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
class AdminErrors {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String,String>> reason(ResponseStatusException e) {
        String message = e.getReason() == null ? "请求未能完成" : e.getReason();
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message",message));
    }
}
