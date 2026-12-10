package vn.musicbox.search.controller;

import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import vn.musicbox.search.dto.SearchDtos.ParseResult;
import vn.musicbox.search.service.SearchIntentService;
import vn.musicbox.shared.security.ClientIp;

/** Turns a search sentence into venue search filters (public). */
@RestController
@Validated
public class SearchController {

    private final SearchIntentService intents;

    public SearchController(SearchIntentService intents) {
        this.intents = intents;
    }

    /** {@code ai=false}: rules only, cheap enough to call while the user is still typing. */
    @GetMapping("/api/search/parse")
    public ParseResult parse(
            @RequestParam @NotBlank(message = "Vui lòng nhập nội dung tìm kiếm")
            @Size(max = 200, message = "Câu tìm kiếm tối đa 200 ký tự") String text,
            @RequestParam(defaultValue = "true") boolean ai,
            HttpServletRequest request) {
        return intents.parse(text, ClientIp.of(request), ai);
    }
}
