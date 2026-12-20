package com.luma.books.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.luma.common.ApiExceptionHandler;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class CatalogControllerTest {
    private final BookProvider provider = mock(BookProvider.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var options =
                new CatalogOptions(
                        URI.create("https://example.invalid"),
                        "",
                        Duration.ofSeconds(1),
                        Duration.ofSeconds(2),
                        0,
                        Duration.ofMinutes(1));
        var catalog = new CatalogService(provider, options);
        mvc =
                MockMvcBuilders.standaloneSetup(new CatalogController(catalog))
                        .setControllerAdvice(
                                new CatalogFailure.Handler(), new ApiExceptionHandler())
                        .build();
    }

    @Test
    void retriesAfterProviderFailureAndCachesAnActualEmptyResult() throws Exception {
        when(provider.name()).thenReturn("openlibrary");
        when(provider.search(any()))
                .thenThrow(CatalogFailure.busy())
                .thenReturn(new BookProvider.Results(List.of(), 0L, true));
        String url = "/api/v1/books?q=Orchard";
        mvc.perform(get(url))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("CATALOG_SERVICE_UNAVAILABLE"));
        for (boolean cached : List.of(false, true)) {
            mvc.perform(get(url))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.cached").value(cached))
                    .andExpect(jsonPath("$.data.total").value(0))
                    .andExpect(jsonPath("$.data.hasNext").value(false))
                    .andExpect(jsonPath("$.data.books").isEmpty());
        }
        verify(provider, times(2)).search(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/suggestions?q=ab", "/books?q=tree&page=0", "/books?q=tree&year=oops"})
    void malformedQueriesNeverReachTheProvider(String path) throws Exception {
        mvc.perform(get("/api/v1" + path))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.traceId").isNotEmpty());
        verifyNoInteractions(provider);
    }

    @Test
    void hidesDatabaseDetailsAndAdvisesRetryOnlyForTransientFailure() throws Exception {
        when(provider.search(any()))
                .thenThrow(new QueryTimeoutException("sensitive SQL"))
                .thenThrow(new DataIntegrityViolationException("sensitive constraint"))
                .thenThrow(new IllegalStateException("sensitive internal state"));
        for (int code : List.of(503, 409, 500)) {
            var result =
                    mvc.perform(get("/api/v1/books?q=forest"))
                            .andExpect(status().is(code))
                            .andExpect(jsonPath("$.status").value(code))
                            .andExpect(jsonPath("$.code").isNotEmpty())
                            .andExpect(jsonPath("$.traceId").isNotEmpty())
                            .andReturn()
                            .getResponse();
            assertThat(result.getContentAsString()).doesNotContain("sensitive", "Exception");
            assertThat(result.getHeader("Retry-After")).isEqualTo(code == 503 ? "3" : null);
        }
    }
}
