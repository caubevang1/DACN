package vn.musicbox.search.controller;

import java.net.InetAddress;
import java.net.UnknownHostException;

import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import vn.musicbox.search.dto.SearchDtos.ParseResult;
import vn.musicbox.search.service.SearchIntentService;

/** Turns a search sentence into venue search filters (public). */
@RestController
@Validated
public class SearchController {

    private final SearchIntentService intents;

    public SearchController(SearchIntentService intents) {
        this.intents = intents;
    }

    @GetMapping("/api/search/parse")
    public ParseResult parse(
            @RequestParam @NotBlank(message = "Vui lòng nhập nội dung tìm kiếm")
            @Size(max = 200, message = "Câu tìm kiếm tối đa 200 ký tự") String text,
            HttpServletRequest request) {
        return intents.parse(text, client(request));
    }

    /** Client IP; X-Forwarded-For is trusted only from a local proxy (Next.js, Nginx). */
    static String client(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank() && isLoopback(remote)) {
            return forwarded.split(",")[0].strip();
        }
        return remote;
    }

    private static boolean isLoopback(String ip) {
        try {
            return ip != null && InetAddress.getByName(ip).isLoopbackAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
