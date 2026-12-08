package com.yunect.devflow.workitem.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Calendar;
import java.util.TimeZone;

/** Shared JDBC helpers for the work-item module. */
final class JdbcTimestamps {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    private JdbcTimestamps() {}

    /** Reads a {@code TIMESTAMP} column stored in UTC as an {@link Instant}. */
    static Instant utcInstant(ResultSet rs, int column) throws SQLException {
        return rs.getTimestamp(column, Calendar.getInstance(UTC)).toInstant();
    }
}
