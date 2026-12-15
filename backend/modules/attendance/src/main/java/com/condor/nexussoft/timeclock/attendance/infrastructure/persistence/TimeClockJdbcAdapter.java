package com.condor.nexussoft.timeclock.attendance.infrastructure.persistence;

import com.condor.nexussoft.timeclock.attendance.domain.TimeClock;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.TimeClockRepositoryPort;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Relojes físicos (V49). La zona sale del centro o, si no la tiene, de la empresa (V1, V3). */
@Repository
public class TimeClockJdbcAdapter implements TimeClockRepositoryPort {

    private static final String SELECT = """
            select tc.id, tc.tenant_id, tc.serial_number, tc.name, tc.work_site_id, tc.allowed_ips, tc.active,
                   tc.last_seen_at, tc.last_ip, coalesce(ws.timezone, c.timezone) as zone
            from time_clocks tc
            join work_sites ws on ws.id = tc.work_site_id
            join companies c on c.id = tc.tenant_id
            """;

    private final JdbcTemplate jdbc;

    public TimeClockJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<TimeClock> findBySerial(String serialNumber) {
        return jdbc.query(SELECT + " where upper(tc.serial_number) = upper(?)", TimeClockJdbcAdapter::map, serialNumber)
                .stream().findFirst();
    }

    @Override
    public Optional<TimeClock> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + " where tc.tenant_id = ? and tc.id = ?", TimeClockJdbcAdapter::map, tenantId, id)
                .stream().findFirst();
    }

    @Override
    public List<TimeClock> findByTenant(UUID tenantId) {
        // Pocos por empresa (uno por entrada física); tope por si acaso.
        return jdbc.query(SELECT + " where tc.tenant_id = ? order by lower(tc.name) limit 500",
                TimeClockJdbcAdapter::map, tenantId);
    }

    @Override
    public boolean serialTaken(String serialNumber, UUID exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from time_clocks where upper(serial_number) = upper(?) and id <> ?)",
                Boolean.class, serialNumber, exceptId == null ? new UUID(0, 0) : exceptId));
    }

    @Override
    public void insert(TimeClock c) {
        jdbc.update("insert into time_clocks (id, tenant_id, serial_number, name, work_site_id, allowed_ips, active) "
                        + "values (?, ?, ?, ?, ?, ?, ?)",
                c.id(), c.tenantId(), c.serialNumber(), c.name(), c.workSiteId(), ips(c), c.active());
    }

    @Override
    public void update(TimeClock c) {
        jdbc.update("update time_clocks set serial_number = ?, name = ?, work_site_id = ?, allowed_ips = ?, active = ? "
                        + "where id = ? and tenant_id = ?",
                c.serialNumber(), c.name(), c.workSiteId(), ips(c), c.active(), c.id(), c.tenantId());
    }

    @Override
    public void delete(UUID tenantId, UUID id) {
        jdbc.update("delete from time_clocks where id = ? and tenant_id = ?", id, tenantId);
    }

    @Override
    public void touch(UUID id, String ip) {
        jdbc.update("update time_clocks set last_seen_at = now(), last_ip = ? where id = ? "
                + "and (last_seen_at is null or last_seen_at < now() - interval '1 minute' or last_ip is distinct from ?)",
                ip, id, ip);
    }

    /** pgjdbc convierte String[] a text[]. */
    private static String[] ips(TimeClock c) {
        return c.allowedIps().toArray(String[]::new);
    }

    private static TimeClock map(ResultSet rs, int i) throws SQLException {
        Array ips = rs.getArray("allowed_ips");
        Timestamp seen = rs.getTimestamp("last_seen_at");
        return new TimeClock(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getString("serial_number"), rs.getString("name"), rs.getObject("work_site_id", UUID.class),
                ips == null ? List.of() : Arrays.asList((String[]) ips.getArray()), rs.getBoolean("active"),
                seen == null ? null : seen.toInstant(), rs.getString("last_ip"), ZoneId.of(rs.getString("zone")));
    }
}
