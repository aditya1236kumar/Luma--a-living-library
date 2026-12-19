package com.luma.auth;

import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import static com.luma.auth.AccountMail.Purpose;
import static com.luma.auth.AccountService.Profile;

@RestController
@RequestMapping("/api/v1")
class AccountController {
    private static final String TOKEN = "[a-zA-Z0-9_-]{43}";
    private final AccountService accounts;
    private final AuthLimits limits;
    private final AuthOptions options;

    AccountController(AccountService accounts, AuthLimits limits, AuthOptions options) {
        this.accounts = accounts;
        this.limits = limits;
        this.options = options;
    }

    record Address(@NotBlank @Email @Size(max=254) @Pattern(regexp="[^\\s,;<>]+") String email) {}
    record Credentials(@NotBlank @Email @Size(max=254) String email,
                       @NotBlank @Size(max=128) String password) {}
    record Registration(@NotBlank @Pattern(regexp=TOKEN) String token,
                        @NotBlank @Size(max=100) String displayName,
                        @NotBlank @Size(min=15, max=128) String password) {}
    record Reset(@NotBlank @Pattern(regexp=TOKEN) String token,
                 @NotBlank @Size(min=15, max=128) String password) {}
    record Name(@NotBlank @Size(max=100) String displayName) {}
    record Confirmation(@NotBlank @Pattern(regexp=TOKEN) String token) {}
    record Session(Profile user, boolean google) {}

    @GetMapping("/auth/csrf")
    Map<String, String> csrf(CsrfToken token) {
        return Map.of("token", token.getToken());
    }

    @GetMapping("/auth/session")
    Session session(@AuthenticationPrincipal Profile user) {
        return new Session(user, options.googleEnabled());
    }

    @PostMapping("/auth/login")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void login(@Valid @RequestBody Credentials body, HttpServletRequest request) {
        var email = body.email().toLowerCase(Locale.ROOT);
        limits.check(request.getRemoteAddr(), "login", email);
        ReaderSession.start(request, accounts.login(email, body.password()));
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request) {
        ReaderSession.end(request);
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void register(@Valid @RequestBody Address body, HttpServletRequest request) {
        String email = body.email().toLowerCase(Locale.ROOT);
        limits.check(request.getRemoteAddr(), "register", email);
        accounts.request(Purpose.REGISTER, email, null);
    }

    @PostMapping("/auth/verify")
    @ResponseStatus(HttpStatus.CREATED)
    void verify(@Valid @RequestBody Registration body, HttpServletRequest request) {
        limits.check(request.getRemoteAddr(), "verify", null);
        accounts.register(body.token(), body.displayName(), body.password());
    }

    @PostMapping("/auth/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void forgot(@Valid @RequestBody Address body, HttpServletRequest request) {
        String email = body.email().toLowerCase(Locale.ROOT);
        limits.check(request.getRemoteAddr(), "forgot", email);
        accounts.request(Purpose.RESET, email, null);
    }

    @PostMapping("/auth/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@Valid @RequestBody Reset body, HttpServletRequest request) {
        limits.check(request.getRemoteAddr(), "reset", null);
        accounts.reset(body.token(), body.password());
    }

    @GetMapping("/me")
    Profile me(@AuthenticationPrincipal Profile user) { return user; }

    @PatchMapping("/me")
    Profile rename(@AuthenticationPrincipal Profile user, @Valid @RequestBody Name body) {
        return accounts.rename(user.id(), body.displayName());
    }

    @PostMapping("/me/deletion-link")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void requestDeletion(@AuthenticationPrincipal Profile user, HttpServletRequest request) {
        limits.check(request.getRemoteAddr(), "delete", user.email());
        accounts.request(Purpose.DELETE, user.email(), user.id());
    }

    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Profile user, @Valid @RequestBody Confirmation body,
                HttpServletRequest request) {
        limits.check(request.getRemoteAddr(), "confirm", null);
        accounts.delete(user.id(), body.token());
        ReaderSession.end(request);
    }

    @GetMapping("/admin/roles")
    java.util.List<String> roleNames() {
        return accounts.roleNames();
    }
}
