package com.condor.nexussoft.timeclock.reporting.application;

/**
 * Cadena de CTEs que parte la asistencia en <b>tramos</b>: el trozo de jornada que transcurre en un
 * mismo centro. Es la base común del resumen por colaborador y del desglose por centro, que la
 * anteponen a su propio {@code WITH}. Compartirla —en vez de duplicar la lógica en dos consultas—
 * es lo que garantiza que los dos reportes no puedan discrepar.
 *
 * <p>La unidad de arriba es la <b>jornada</b>: cada ENTRADA abre una y la SALIDA que le sigue la
 * cierra. Dentro, cada marca abre un tramo que dura hasta la siguiente, y el centro del tramo es el
 * de la marca que lo abre. Eso funciona porque RN-12 garantiza que los tramos de una jornada son
 * contiguos y sin solape: {@code CAMBIO_SITIO} es el único evento que mueve el centro, y SALIDA y los
 * descansos exigen registrarse donde la jornada está abierta, así que un descanso nunca queda a
 * caballo de un cambio de sitio.</p>
 *
 * <p>Por construcción la suma de los tramos de una jornada es su total,
 * {@code (salida − entrada) − descansos}.</p>
 *
 * <p>Cada tramo lleva el proyecto de la marca que lo abre (RN-67, iteración 14), para el desglose por
 * proyecto. Con {@link #ctes(boolean) ctes(true)} solo entran las marcas de un proyecto: así el
 * resumen y el desglose por centro se filtran por proyecto sin repetir la lógica.</p>
 *
 * <p><b>Fecha de la jornada y corte del rango.</b> Cada jornada se fecha con el día <b>local</b> de
 * su ENTRADA, en la zona del horario de su turno, si no la de su centro y si no la de la empresa
 * (la misma cascada que usa el registro, {@code ShiftZoneAdapter}). Entra al reporte la jornada
 * cuya ENTRADA cae en {@code [:fromDate, :toDate]} y se cuenta <b>completa</b>, aunque su SALIDA
 * caiga después del rango: un turno nocturno que empieza el último día del corte suma sus horas
 * ese día, y su salida del día siguiente no se pierde. Antes el rango se cortaba a medianoche UTC
 * —las 18:00 en México—: quien salía después de esa hora el último día del corte se quedaba sin
 * horas ese día.</p>
 *
 * <p>Para eso las marcas se leen con un margen alrededor del rango ({@link #LEAD_MARGIN} antes,
 * {@link #TRAIL_MARGIN} después): alcanza para el desfase de cualquier zona (±14 h) más una
 * jornada larga. Lo que queda fuera de ese margen es una jornada sin cerrar, que no suma horas.</p>
 *
 * <p>Requiere los parámetros {@code :tenant}, {@code :fromDate}, {@code :toDate} y, si se filtra
 * por proyecto, {@code :project}. Ver {@link #params}.</p>
 */
final class JourneySegmentsSql {

    private JourneySegmentsSql() {
    }

    /** Margen de lectura antes del rango: el desfase máximo de una zona respecto de UTC, redondeado. */
    static final java.time.Duration LEAD_MARGIN = java.time.Duration.ofDays(1);

    /** Margen de lectura después del rango: desfase de zona más una jornada larga sin partir. */
    static final java.time.Duration TRAIL_MARGIN = java.time.Duration.ofDays(2);

    /** Sin filtro de proyecto. */
    static final String CTES = ctes(false);

    /**
     * Parámetros comunes a los reportes que anteponen estos CTEs: tenant, fechas del rango y
     * ventana de lectura de marcas ({@code :fromTs}/{@code :toTsExcl}, ya con los márgenes).
     */
    static org.springframework.jdbc.core.namedparam.MapSqlParameterSource params(
            java.util.UUID tenantId, java.time.LocalDate from, java.time.LocalDate to) {
        java.time.Instant fromTs = from.atStartOfDay().toInstant(java.time.ZoneOffset.UTC).minus(LEAD_MARGIN);
        java.time.Instant toTsExcl = to.plusDays(1).atStartOfDay().toInstant(java.time.ZoneOffset.UTC).plus(TRAIL_MARGIN);
        return new org.springframework.jdbc.core.namedparam.MapSqlParameterSource()
                .addValue("tenant", tenantId)
                .addValue("fromDate", from)
                .addValue("toDate", to)
                .addValue("fromTs", java.sql.Timestamp.from(fromTs))
                .addValue("toTsExcl", java.sql.Timestamp.from(toTsExcl));
    }

    /**
     * Sin el {@code WITH} inicial ni la coma final: el llamador encadena sus propios CTEs.
     * {@code byProject} limita las marcas a {@code :project}.
     */
    static String ctes(boolean byProject) {
        return TEMPLATE.replace("/*PROJECT*/", byProject ? " AND ar.project_id = :project" : "");
    }

    private static final String TEMPLATE = """
            -- Marcas aceptadas del rango, numerando la jornada: el contador acumulado de ENTRADAs
            -- cambia de valor justo en cada ENTRADA, así que agrupa cada bloque ENTRADA..(antes de
            -- la siguiente). Las marcas anteriores a la primera ENTRADA del rango quedan en 0.
            -- La hora de cada marca es la del evento (V41): la de recepción salvo en un registro sin
            -- conexión respaldado por un QR rotativo, que llega más tarde de cuando ocurrió. Se sigue
            -- llamando server_time para no tocar el resto de la cadena. :fromTs/:toTsExcl ya traen
            -- el margen de lectura alrededor del rango; el filtro por recepción se amplía además
            -- hasta la antigüedad máxima offline (72 h) para alcanzar esas marcas tardías y
            -- conservar la poda de particiones.
            punch AS (
                SELECT ar.id AS record_id,
                       ar.user_id,
                       ar.work_site_id,
                       ar.project_id,
                       ar.shift_id,
                       ar.event_type,
                       COALESCE(ar.event_time, ar.server_time) AS server_time,
                       -- Descanso de una categoría pagada (V30): su tramo cuenta como trabajado.
                       COALESCE(bt.paid, false) AS paid_break,
                       count(*) FILTER (WHERE ar.event_type = 'ENTRADA')
                           OVER (PARTITION BY ar.user_id ORDER BY COALESCE(ar.event_time, ar.server_time)
                                 ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS journey_no
                FROM attendance_records ar
                LEFT JOIN attendance_break_types bt
                       ON bt.id = ar.break_type_id AND bt.tenant_id = ar.tenant_id
                WHERE ar.tenant_id = :tenant AND ar.status = 'ACCEPTED'
                  AND ar.server_time >= :fromTs
                  AND ar.server_time < CAST(:toTsExcl AS timestamptz) + INTERVAL '72 hours'
                  AND COALESCE(ar.event_time, ar.server_time) >= :fromTs
                  AND COALESCE(ar.event_time, ar.server_time) < :toTsExcl/*PROJECT*/
            ),
            journey_raw AS (
                SELECT p.user_id,
                       p.journey_no,
                       min(p.server_time) FILTER (WHERE p.event_type = 'ENTRADA') AS entry_at,
                       max(p.server_time) FILTER (WHERE p.event_type = 'SALIDA')  AS exit_at,
                       -- El turno y el centro los fija la ENTRADA que abre la jornada (uuid no
                       -- tiene min/max).
                       (array_agg(p.shift_id ORDER BY p.server_time)
                           FILTER (WHERE p.event_type = 'ENTRADA'))[1] AS shift_id,
                       (array_agg(p.work_site_id ORDER BY p.server_time)
                           FILTER (WHERE p.event_type = 'ENTRADA'))[1] AS entry_site_id,
                       (array_agg(p.project_id ORDER BY p.server_time)
                           FILTER (WHERE p.event_type = 'ENTRADA'))[1] AS entry_project_id,
                       -- La ENTRADA identifica la jornada: contra ella se guarda la aprobación del
                       -- extra (V44).
                       (array_agg(p.record_id ORDER BY p.server_time)
                           FILTER (WHERE p.event_type = 'ENTRADA'))[1] AS entry_record_id
                FROM punch p
                WHERE p.journey_no > 0
                GROUP BY p.user_id, p.journey_no
            ),
            -- Zonas válidas, leídas una sola vez: una zona mal escrita en un horario, centro o
            -- empresa se ignora (se pasa a la siguiente de la cascada) en vez de romper el reporte.
            tz_valid AS MATERIALIZED (
                SELECT name FROM pg_timezone_names
            ),
            -- Día local de la ENTRADA (ver la documentación de la clase) y filtro del rango: solo
            -- entran las jornadas que empiezan dentro de él, completas.
            journey AS (
                SELECT j.user_id, j.journey_no, j.entry_at, j.exit_at, j.shift_id, z.d,
                       j.entry_site_id, j.entry_project_id, j.entry_record_id,
                       -- Inicio programado del turno ese día local, para no contar la llegada
                       -- anticipada como extra (V43). Nulo sin turno.
                       ((z.d + sh.start_time) AT TIME ZONE z.tz) AS shift_start_at
                FROM journey_raw j
                LEFT JOIN shifts sh    ON sh.id = j.shift_id AND sh.tenant_id = :tenant
                LEFT JOIN schedules sc ON sc.id = sh.schedule_id AND sc.tenant_id = :tenant
                LEFT JOIN work_sites ws ON ws.id = j.entry_site_id AND ws.tenant_id = :tenant
                LEFT JOIN companies c  ON c.id = :tenant
                CROSS JOIN LATERAL (
                    SELECT COALESCE(
                               (SELECT name FROM tz_valid WHERE name = NULLIF(sc.timezone, '')),
                               (SELECT name FROM tz_valid WHERE name = NULLIF(ws.timezone, '')),
                               (SELECT name FROM tz_valid WHERE name = NULLIF(c.timezone, '')),
                               'UTC') AS tz
                ) zt
                CROSS JOIN LATERAL (
                    SELECT zt.tz, (j.entry_at AT TIME ZONE zt.tz)::date AS d
                ) z
                WHERE j.entry_at IS NOT NULL
                  AND z.d BETWEEN :fromDate AND :toDate
            ),
            -- Jornada neta contratada de cada turno: contra ella se miden las extras. Con jornada
            -- legal (V48, LFT art. 61) no pasa del máximo diario: lo que exceda es extra.
            shift_net AS (
                SELECT sh.id,
                       LEAST(GREATEST(0,
                           (EXTRACT(EPOCH FROM (sh.end_time - sh.start_time)) / 60.0
                             + CASE WHEN sh.crosses_midnight THEN 1440 ELSE 0 END)
                           - sh.break_minutes),
                             CASE sh.workday_type WHEN 'DIURNA' THEN 480 WHEN 'NOCTURNA' THEN 420
                                                  WHEN 'MIXTA' THEN 450 END) AS net_minutes
                FROM shifts sh
                WHERE sh.tenant_id = :tenant
            ),
            segment AS (
                SELECT p.user_id,
                       p.journey_no,
                       p.work_site_id,
                       p.project_id,
                       p.event_type,
                       p.paid_break,
                       p.server_time AS started_at,
                       lead(p.server_time) OVER (PARTITION BY p.user_id, p.journey_no
                                                 ORDER BY p.server_time) AS ended_at
                FROM punch p
                WHERE p.journey_no > 0
                  -- Solo las jornadas del rango: las del margen de lectura no se reportan.
                  AND EXISTS (SELECT 1 FROM journey j
                              WHERE j.user_id = p.user_id AND j.journey_no = p.journey_no)
            ),
            -- Solo cuenta el tramo que arranca con el colaborador trabajando —el mismo criterio que
            -- AttendanceSequenceValidator.isWorking—: el que abre INICIO_DESCANSO es el descanso, y
            -- tras la SALIDA no hay nada. Una jornada sin SALIDA no suma horas. Excepción: el
            -- descanso de una categoría pagada (V30) cuenta como trabajado.
            segment_work AS (
                SELECT s.user_id,
                       s.journey_no,
                       s.work_site_id,
                       s.project_id,
                       s.started_at,
                       j.d,
                       j.shift_id,
                       CASE WHEN s.ended_at IS NOT NULL
                                 AND (s.event_type IN ('ENTRADA', 'FIN_DESCANSO', 'CAMBIO_SITIO')
                                      OR (s.event_type = 'INICIO_DESCANSO' AND s.paid_break))
                                 AND j.exit_at IS NOT NULL AND j.exit_at > j.entry_at
                            THEN EXTRACT(EPOCH FROM (s.ended_at - s.started_at)) / 60.0
                            ELSE 0 END AS worked_min
                FROM segment s
                JOIN journey j ON j.user_id = s.user_id AND j.journey_no = s.journey_no
            ),
            journey_worked AS (
                SELECT sw.user_id,
                       sw.journey_no,
                       sum(sw.worked_min) AS worked_min,
                       max(sn.net_minutes) AS net_min
                FROM segment_work sw
                LEFT JOIN shift_net sn ON sn.id = sw.shift_id
                GROUP BY sw.user_id, sw.journey_no
            ),
            -- Reglas de tiempo extra (V43): la política del centro de la ENTRADA si tiene una propia,
            -- si no la de la empresa; sin ninguna, todo apagado y todos elegibles (el cálculo previo).
            -- outside_min es el tiempo fuera de horario real, que se conserva para auditoría;
            -- overtime_min es el extra pagable, tras las reglas y la elegibilidad, en este orden:
            -- llegada anticipada → tolerancia de salida → mínimo diario → redondeo hacia abajo.
            journey_overtime AS (
                SELECT jw.user_id,
                       jw.journey_no,
                       j.entry_record_id,
                       COALESCE(GREATEST(0, jw.worked_min - jw.net_min), 0) AS outside_min,
                       pay.payable_min,
                       COALESCE(pol.requires_approval, false) AS requires_approval,
                       oa.status AS approval_status,
                       -- Con aprobación (V44) solo cuenta lo aprobado, nunca más de lo calculado;
                       -- lo pendiente o rechazado no se paga.
                       CASE WHEN NOT COALESCE(pol.requires_approval, false) THEN pay.payable_min
                            WHEN oa.status = 'APPROVED'
                                 THEN LEAST(pay.payable_min, COALESCE(oa.approved_minutes, pay.payable_min))
                            ELSE 0 END AS overtime_min,
                       CASE WHEN COALESCE(pol.requires_approval, false) AND oa.status IS NULL
                            THEN pay.payable_min ELSE 0 END AS pending_min
                FROM journey_worked jw
                JOIN journey j ON j.user_id = jw.user_id AND j.journey_no = jw.journey_no
                LEFT JOIN LATERAL (
                    SELECT op.*
                    FROM overtime_policies op
                    WHERE op.tenant_id = :tenant
                      AND (op.work_site_id = j.entry_site_id OR op.work_site_id IS NULL)
                    ORDER BY (op.work_site_id IS NULL)
                    LIMIT 1
                ) pol ON true
                -- Minutos de llegada anticipada: antes del inicio programado, acotados a 6 h para no
                -- confundir con el turno de otro día una entrada muy tardía.
                CROSS JOIN LATERAL (
                    SELECT CASE WHEN COALESCE(pol.ignore_early_arrival, false)
                                     AND j.shift_start_at > j.entry_at
                                     AND j.shift_start_at - j.entry_at <= INTERVAL '6 hours'
                                THEN EXTRACT(EPOCH FROM (j.shift_start_at - j.entry_at)) / 60.0
                                ELSE 0 END AS early_min
                ) ea
                CROSS JOIN LATERAL (
                    SELECT GREATEST(0, jw.worked_min - ea.early_min - jw.net_min) AS v
                ) r1
                CROSS JOIN LATERAL (
                    SELECT CASE WHEN COALESCE(pol.exit_tolerance_enabled, false)
                                THEN GREATEST(0, r1.v - pol.exit_tolerance_min) ELSE r1.v END AS v
                ) r2
                CROSS JOIN LATERAL (
                    SELECT CASE WHEN COALESCE(pol.daily_minimum_enabled, false) AND r2.v < pol.daily_minimum_min
                                THEN 0 ELSE r2.v END AS v
                ) r3
                CROSS JOIN LATERAL (
                    SELECT CASE COALESCE(pol.eligibility, 'ALL')
                               WHEN 'ALL' THEN true
                               WHEN 'NONE' THEN false
                               ELSE EXISTS (
                                   SELECT 1 FROM overtime_eligible oe
                                   WHERE oe.policy_id = pol.id
                                     AND ((oe.kind = 'USER' AND oe.ref_id = j.user_id)
                                       OR (oe.kind = 'WORK_SITE' AND oe.ref_id = j.entry_site_id)
                                       OR (oe.kind = 'SHIFT' AND oe.ref_id = j.shift_id)
                                       OR (oe.kind = 'PROJECT' AND oe.ref_id = j.entry_project_id)))
                           END AS eligible
                ) el
                CROSS JOIN LATERAL (
                    SELECT CASE WHEN jw.net_min IS NULL OR NOT el.eligible THEN 0
                                WHEN pol.rounding_enabled
                                     THEN floor(r3.v / pol.rounding_block_min) * pol.rounding_block_min
                                ELSE r3.v END AS payable_min
                ) pay
                LEFT JOIN overtime_approvals oa
                       ON oa.tenant_id = :tenant AND oa.entry_record_id = j.entry_record_id
            ),
            -- Minutos trabajados acumulados desde el FINAL de la jornada: sirve para saber qué parte
            -- de cada tramo cae dentro de los últimos minutos, que son los que son extra.
            segment_tail AS (
                SELECT sw.user_id, sw.journey_no, sw.work_site_id, sw.project_id, sw.started_at, sw.d, sw.worked_min,
                       sum(sw.worked_min) OVER (PARTITION BY sw.user_id, sw.journey_no
                                                ORDER BY sw.started_at DESC
                                                ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS tail_min
                FROM segment_work sw
            ),
            -- Las extras de la jornada son sus últimos minutos trabajados, así que se imputan al
            -- centro donde se produjeron: si el excedente cabe en el último tramo va entero ahí, y si
            -- lo desborda, el resto sube al tramo anterior.
            segment_final AS (
                SELECT st.user_id, st.work_site_id, st.project_id, st.started_at, st.d, st.worked_min,
                       GREATEST(0, LEAST(st.tail_min, COALESCE(jo.overtime_min, 0))
                                   - (st.tail_min - st.worked_min)) AS overtime_min,
                       GREATEST(0, LEAST(st.tail_min, COALESCE(jo.outside_min, 0))
                                   - (st.tail_min - st.worked_min)) AS outside_min
                FROM segment_tail st
                LEFT JOIN journey_overtime jo
                       ON jo.user_id = st.user_id AND jo.journey_no = st.journey_no
            )""";
}
