package com.luma.library;

import java.util.List;
import java.util.UUID;

import com.luma.auth.AccountService.Profile;
import com.luma.books.discovery.BookProvider;
import com.luma.books.discovery.WorkImport;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me/library")
class PersonalLibraryController {
    private final LibraryService library;
    private final WorkImport importer;
    private final BookProvider provider;

    PersonalLibraryController(LibraryService library, WorkImport importer, BookProvider provider) {
        this.library = library;
        this.importer = importer;
        this.provider = provider;
    }

    @GetMapping
    List<LibraryService.Entry> entries(@AuthenticationPrincipal Profile user,
            @RequestParam(defaultValue="0") @Min(0) @Max(10000) int page,
            @RequestParam(defaultValue="100") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue="") @Size(max=200) String q,
            @RequestParam(required=false) ReadingProgress.Status status,
            @RequestParam(required=false) UUID shelf,
            @RequestParam(defaultValue="") @Size(max=40) String tag,
            @RequestParam(defaultValue="false") boolean favorites,
            @RequestParam(required=false) UUID after,
            @RequestParam(defaultValue="false") boolean editionsOnly) {
        if (after != null && page != 0) throw new com.luma.auth.AccountProblem(HttpStatus.BAD_REQUEST,
                "Use a cursor or a page number, not both.");
        return library.entries(user.id(), page, size, q, status, shelf, tag, favorites, after, editionsOnly);
    }

    @PutMapping("/{key}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void save(@AuthenticationPrincipal Profile user, @PathVariable String key,
              @RequestParam(defaultValue="UTC") String zone, @Valid @RequestBody LibraryUpdate body) {
        body.check(java.time.LocalDate.now(com.luma.common.ReaderTime.zone(zone)));
        if (provider.validId(key) && body.version() == null) importer.ensureKnown(key);
        library.save(user.id(), key, body);
    }

    @DeleteMapping("/{key}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal Profile user, @PathVariable String key,
                @RequestParam @Min(0) long version) {
        library.remove(user.id(), key, version);
    }

    record ShelfName(@NotBlank @Size(max=100) String name) {}
    enum Layout { GRID, LIST }

    @GetMapping("/organization")
    LibraryService.Organization organization(@AuthenticationPrincipal Profile user) {
        return library.organization(user.id());
    }

    @PutMapping("/organization/view")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void layout(@AuthenticationPrincipal Profile user, @RequestParam Layout view) {
        library.view(user.id(), view);
    }

    @PostMapping("/shelves")
    @ResponseStatus(HttpStatus.CREATED)
    LibraryService.Shelf create(@AuthenticationPrincipal Profile user, @Valid @RequestBody ShelfName body) {
        return library.shelf(user.id(), null, null, body.name());
    }

    @PutMapping("/shelves/{id}")
    LibraryService.Shelf rename(@AuthenticationPrincipal Profile user, @PathVariable UUID id,
            @RequestParam @Min(0) long version, @Valid @RequestBody ShelfName body) {
        return library.shelf(user.id(), id, version, body.name());
    }

    @DeleteMapping("/shelves/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Profile user, @PathVariable UUID id,
                @RequestParam @Min(0) long version) {
        library.deleteShelf(user.id(), id, version);
    }
}
