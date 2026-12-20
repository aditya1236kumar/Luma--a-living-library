package com.luma.library;

import static org.assertj.core.api.Assertions.*;

import com.luma.auth.AccountProblem;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LibraryUpdateTest {
    private static final LocalDate TODAY = LocalDate.of(2024, 2, 29);

    private LibraryUpdate change(
            ReadingProgress.Status status,
            int percent,
            Integer page,
            Integer pages,
            LocalDate started,
            LocalDate finished,
            String... tags) {
        return new LibraryUpdate(
                status,
                percent,
                null,
                false,
                page,
                pages,
                started,
                finished,
                List.of(),
                List.of(tags),
                null,
                null);
    }

    @ParameterizedTest
    @CsvSource({
        "TO_READ,1,1,100",
        "READING,100,3,3",
        "FINISHED,99,99,100",
        "READING,33,1,",
        "READING,33,,3",
        "READING,34,1,3",
        "READING,50,3,2"
    })
    void inconsistentStateIsRejectedBeforeWriting(
            ReadingProgress.Status status, int percent, Integer page, Integer total) {
        assertThatThrownBy(() -> change(status, percent, page, total, null, null).check(TODAY))
                .isInstanceOf(AccountProblem.class);
    }

    @Test
    void handlesTruncationAndLargePageCountsWithoutOverflow() {
        change(ReadingProgress.Status.READING, 33, 1, 3, TODAY, null).check(TODAY);
        change(
                        ReadingProgress.Status.FINISHED,
                        100,
                        Integer.MAX_VALUE,
                        Integer.MAX_VALUE,
                        TODAY,
                        TODAY)
                .check(TODAY);
    }

    @Test
    void rejectsFutureDatesReversedDatesAndEquivalentTags() {
        for (var update :
                List.of(
                        change(
                                ReadingProgress.Status.FINISHED,
                                100,
                                null,
                                null,
                                TODAY,
                                TODAY.minusDays(1)),
                        change(
                                ReadingProgress.Status.READING,
                                50,
                                null,
                                null,
                                TODAY.plusDays(1),
                                null),
                        change(
                                ReadingProgress.Status.READING,
                                50,
                                null,
                                null,
                                TODAY,
                                null,
                                "Art",
                                " art "))) {
            assertThatThrownBy(() -> update.check(TODAY)).isInstanceOf(AccountProblem.class);
        }
    }
}
