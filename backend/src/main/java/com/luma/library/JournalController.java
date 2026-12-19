package com.luma.library;

import java.util.List;
import java.util.UUID;

import com.luma.auth.AccountService.Profile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me/library/{key}/journal/{kind}")
class JournalController {
    private final JournalService journal;

    JournalController(JournalService journal) {
        this.journal = journal;
    }

    @GetMapping
    List<JournalService.Item> list(@AuthenticationPrincipal Profile user, @PathVariable String key,
            @PathVariable JournalService.Kind kind, @RequestParam(defaultValue="0") @Min(0) @Max(10000) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return journal.list(user.id(), key, kind, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    JournalService.Item create(@AuthenticationPrincipal Profile user, @PathVariable String key,
            @PathVariable JournalService.Kind kind, @Valid @RequestBody JournalService.Input body) {
        return journal.write(user.id(), key, kind, null, null, body);
    }

    @PutMapping("/{id}")
    JournalService.Item edit(@AuthenticationPrincipal Profile user, @PathVariable String key,
            @PathVariable JournalService.Kind kind, @PathVariable UUID id, @RequestParam @Min(0) long version,
            @Valid @RequestBody JournalService.Input body) {
        return journal.write(user.id(), key, kind, id, version, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Profile user, @PathVariable String key,
            @PathVariable JournalService.Kind kind, @PathVariable UUID id, @RequestParam @Min(0) long version) {
        journal.delete(user.id(), key, kind, id, version);
    }
}
