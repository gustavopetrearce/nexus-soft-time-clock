-- =====================================================================
-- V48 — Turnos mixtos
--
-- 1) Días de la semana por asignación: weekdays es una máscara ISO (bit 0 = lunes … bit 6 =
--    domingo). NULL conserva el comportamiento previo: el turno rige todos los días al checar y
--    el reporte espera de lunes a viernes.
-- 2) Rotación: every_weeks = N hace que la asignación rija una semana de cada N, contando desde
--    la semana (lunes) de valid_from. Dos asignaciones con N = 2 que empiezan en semanas
--    consecutivas alternan.
-- 3) Jornada legal del turno (LFT art. 60-61): DIURNA 8 h, NOCTURNA 7 h, MIXTA 7.5 h. Con ella,
--    las extras se miden contra min(jornada neta del turno, máximo legal). NULL = como antes.
-- =====================================================================

ALTER TABLE shift_assignments
    ADD COLUMN weekdays    smallint CHECK (weekdays IS NULL OR weekdays BETWEEN 1 AND 127),
    ADD COLUMN every_weeks smallint NOT NULL DEFAULT 1 CHECK (every_weeks BETWEEN 1 AND 8);

ALTER TABLE shifts
    ADD COLUMN workday_type varchar(10) CHECK (workday_type IN ('DIURNA', 'NOCTURNA', 'MIXTA'));
