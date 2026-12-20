package com.luma.auth;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;

class CatalogLimitTest {
    @Test
    void rejectsExcessCatalogTrafficWithoutBlockingOtherPeersOrHealth() throws Exception {
        var meters=new SimpleMeterRegistry();
        var filter=new CatalogLimit(meters,1);
        var request=new MockHttpServletRequest();
        request.setServletPath("/api/v1/books");
        filter.doFilter(request,new MockHttpServletResponse(),(req,res)->{});
        var rejected=new MockHttpServletResponse();
        filter.doFilter(request,rejected,(req,res)->{throw new AssertionError();});
        assertThat(rejected.getStatus()).isEqualTo(429);
        assertThat(rejected.getHeader("Retry-After")).isEqualTo("60");
        request.setServletPath("/api/v1/health");
        filter.doFilter(request,new MockHttpServletResponse(),(req,res)->{});
        request.setRemoteAddr("192.0.2.1");
        request.setServletPath("/api/v1/books");
        filter.doFilter(request,new MockHttpServletResponse(),(req,res)->{});
        assertThat(meters.counter("luma.catalog.rejected").count()).isOne();
    }
}
