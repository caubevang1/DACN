package vn.musicbox.shared.controller;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Trạng thái API Server và kết nối cơ sở dữ liệu, dùng cho frontend và kiểm tra khi triển khai. */
@RestController
@RequestMapping("/api")
public class HealthController {

    private final JdbcClient jdbc;
    private final Environment env;

    public HealthController(JdbcClient jdbc, Environment env) {
        this.jdbc = jdbc;
        this.env = env;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> db = new LinkedHashMap<>();
        boolean up;
        try {
            db.put("user", jdbc.sql("SELECT current_user").query(String.class).single());
            db.put("venues", jdbc.sql("SELECT count(*) FROM venues").query(Long.class).single());
            up = true;
        } catch (DataAccessException e) {
            up = false;
        }
        db.put("status", up ? "UP" : "DOWN");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", up ? "UP" : "DOWN");
        body.put("profiles", Arrays.asList(env.getActiveProfiles()));
        body.put("db", db);
        return ResponseEntity.status(up ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE).body(body);
    }
}
