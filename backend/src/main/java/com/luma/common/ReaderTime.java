package com.luma.common;

import java.time.ZoneId;
import java.util.Set;
import com.luma.auth.AccountProblem;
import org.springframework.http.HttpStatus;

public final class ReaderTime {
    private static final Set<String> ZONES = ZoneId.getAvailableZoneIds();

    private ReaderTime() {}

    public static ZoneId zone(String name) {
        if (!ZONES.contains(name)) {
            throw new AccountProblem(HttpStatus.BAD_REQUEST, "Choose a valid region time zone.");
        }
        return ZoneId.of(name);
    }
}
