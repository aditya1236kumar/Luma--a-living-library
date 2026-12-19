package com.luma.documents;

import java.util.List;
import java.util.UUID;
import com.luma.auth.AccountService.Profile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/me/documents")
class DocumentController {
    private final DocumentService service;

    DocumentController(DocumentService service) { this.service = service; }

    record Edit(@NotBlank @Size(max=255) String label, @NotNull @Size(max=80) String folder,
                @NotNull @Min(0) Long version) {}

    @GetMapping
    DocumentService.Listing list(@AuthenticationPrincipal Profile user,
            @RequestParam(defaultValue="") @Size(max=200) String q,
            @RequestParam(defaultValue="") @Size(max=80) String folder,
            @RequestParam(defaultValue="0") @Min(0) @Max(10000) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return service.list(user.id(), q, folder, page, size);
    }

    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    DocumentService.View upload(@AuthenticationPrincipal Profile user, @RequestPart MultipartFile file,
            @RequestParam Document.RightsBasis rights, @RequestParam(defaultValue="") @Size(max=80) String folder) {
        return service.upload(user.id(), file, rights, folder);
    }

    @GetMapping("/{id}")
    DocumentService.View read(@AuthenticationPrincipal Profile user, @PathVariable UUID id) {
        return service.get(user.id(), id);
    }

    @GetMapping("/{id}/chunks")
    List<DocumentService.Passage> preview(@AuthenticationPrincipal Profile user, @PathVariable UUID id,
            @RequestParam(defaultValue="0") @Min(0) @Max(10000) int page,
            @RequestParam(defaultValue="10") @Min(1) @Max(50) int size) {
        return service.preview(user.id(), id, page, size);
    }

    @PutMapping("/{id}")
    DocumentService.View edit(@AuthenticationPrincipal Profile user, @PathVariable UUID id,
                              @Valid @RequestBody Edit edit) {
        return service.edit(user.id(), id, edit.version(), edit.label(), edit.folder());
    }

    @PostMapping("/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    DocumentService.View retry(@AuthenticationPrincipal Profile user, @PathVariable UUID id,
                               @RequestParam @Min(0) long version) {
        return service.retry(user.id(),id,version);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void delete(@AuthenticationPrincipal Profile user, @PathVariable UUID id,
                @RequestParam @Min(0) long version) {
        service.remove(user.id(),id,version);
    }
}
