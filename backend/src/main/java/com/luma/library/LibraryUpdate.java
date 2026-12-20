package com.luma.library;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.luma.auth.AccountProblem;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;

record LibraryUpdate(@NotNull ReadingProgress.Status status, @NotNull @Min(0) @Max(100) Integer percent,
                     @Min(0) Long version, Boolean favorite, @Min(0) Integer currentPage,
                     @Positive Integer totalPages, LocalDate startedOn,
                     LocalDate completedOn, @Size(max=100) List<@NotNull UUID> shelfIds,
                     @Size(max=30) List<@NotBlank @Size(max=40) @Pattern(regexp="[^,]+") String> tags,
                     @Min(1) @Max(5) Integer rating, @Size(max=10000) String review) {

    void check(LocalDate today) {
        if (startedOn != null && startedOn.isAfter(today) || completedOn != null && completedOn.isAfter(today)) {
            throw invalid("Reading dates cannot be in the future.");
        }
        boolean finished = status == ReadingProgress.Status.FINISHED;
        boolean waiting = status == ReadingProgress.Status.TO_READ;
        if (finished != (percent == 100) || (waiting && (percent != 0 || startedOn != null))
                || (completedOn != null && (!finished || startedOn != null && completedOn.isBefore(startedOn)))) {
            throw invalid("Check the reading status, percentage and dates.");
        }
        if ((currentPage == null) != (totalPages == null) || currentPage != null &&
                (currentPage > totalPages || (waiting && currentPage > 0)
                || (long) currentPage * 100 / totalPages != percent)) {
            throw invalid("Enter matching page counts and percentage.");
        }
        if (shelfIds != null && shelfIds.stream().distinct().count() != shelfIds.size()
                || tags != null && tags.stream().map(t -> t.strip().toLowerCase(Locale.ROOT))
                    .distinct().count() != tags.size()) {
            throw invalid("Select each shelf and tag only once.");
        }
    }

    private AccountProblem invalid(String detail) {
        return new AccountProblem(HttpStatus.BAD_REQUEST, detail);
    }
}
