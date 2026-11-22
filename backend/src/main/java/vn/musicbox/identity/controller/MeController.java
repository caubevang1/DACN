package vn.musicbox.identity.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import vn.musicbox.identity.dto.AuthDtos.UpdateProfileRequest;
import vn.musicbox.identity.dto.AuthDtos.UserResponse;
import vn.musicbox.identity.service.AccountService;
import vn.musicbox.shared.security.CurrentUser;

/** Thông tin cá nhân của người dùng đang đăng nhập. */
@RestController
@RequestMapping("/api/me")
@Profile("api")
public class MeController {

    private final AccountService accounts;

    public MeController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    public UserResponse me() {
        return accounts.me(CurrentUser.id());
    }

    @PatchMapping
    public UserResponse update(@Valid @RequestBody UpdateProfileRequest req) {
        return accounts.updateProfile(CurrentUser.id(), req);
    }
}
