package com.luma.recommendations;

import java.util.List;
import com.luma.auth.AccountService.Profile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me/recommendations")
class RecommendationController {
    private final PreferenceService preferences;

    RecommendationController(PreferenceService preferences) {
        this.preferences = preferences;
    }

    record Settings(@NotNull Boolean history,
                    @NotNull @Size(max=12) List<@NotBlank @Size(max=100) @Pattern(regexp="[^\\p{Cc}]+") String> genres,
                    @NotNull @Size(max=12) List<@NotBlank @Size(max=100) @Pattern(regexp="[^\\p{Cc}]+") String> authors) {}
    record Dismissal(@NotEmpty @Size(max=3) List<@NotNull @Size(max=400)
            @Pattern(regexp="(OL[0-9]{1,15}W|[0-9]{9}[0-9X]|97[89][0-9]{10}|work:[^\\p{Cc}]+)") String> keys) {}

    @GetMapping
    PreferenceService.Preferences read(@AuthenticationPrincipal Profile user) {
        return preferences.read(user.id());
    }

    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@AuthenticationPrincipal Profile user, @Valid @RequestBody Settings body) {
        preferences.update(user.id(), body);
    }

    @PostMapping("/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void dismiss(@AuthenticationPrincipal Profile user, @Valid @RequestBody Dismissal body) {
        preferences.dismiss(user.id(), body.keys());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@AuthenticationPrincipal Profile user) {
        preferences.reset(user.id());
    }
}
