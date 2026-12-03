-- Limpieza para empezar a guardar los datos de los termos desde cero (aplicada el 2026-12-03).
-- Antes se vaciaron a mano las lecturas, alertas, contenedores, asignaciones, lotes, jornadas,
-- incidentes e informes, que venían de los IDs aleatorios del firmware anterior y de pruebas.
-- Este script termina la limpieza. No toca usuarios, sesiones ni protocolos.
-- Se puede volver a ejecutar: solo borra lo que nada referencia y solo reinicia tablas vacías.
SET lock_timeout = '5s';
BEGIN;

-- 1) Termos de prueba del vínculo antiguo (/api/v1/device): ni la web ni el móvil lo usan ya.
--    Hoy un termo se registra en containers y se vincula con container_assignments.
DELETE FROM devices;

-- 2) Perfiles de vacuna sobrantes: los antiguos "(2 a 8 °C)" y el duplicado "Influenza"
--    (la semilla usa "Influenza inactivada"). Solo si nada los referencia.
DELETE FROM vaccine_profiles v
WHERE v.name IN ('Pentavalente + Neumococo conjugada (2 a 8 °C)', 'Pentavalente (2 a 8 °C)', 'Influenza')
  AND EXISTS (SELECT 1 FROM vaccine_profiles s WHERE s.name = 'Influenza inactivada')
  AND NOT EXISTS (SELECT 1 FROM container_profiles c WHERE c.profile_id = v.id)
  AND NOT EXISTS (SELECT 1 FROM vaccine_lots l WHERE l.vaccine_id = v.id)
  AND NOT EXISTS (SELECT 1 FROM vaccine_products p WHERE p.vaccine_id = v.id);

-- 3) Los IDs vuelven a empezar en 1 en las tablas de termos que quedaron vacías.
DO $$
DECLARE t text; n bigint; seq text;
BEGIN
  FOREACH t IN ARRAY ARRAY['readings', 'alerts', 'container_assignments', 'vaccine_lots', 'vaccine_products',
                           'jornadas', 'incidents', 'incident_analyses', 'incident_evidence', 'incident_questions',
                           'reports', 'report_versions', 'forecast_events', 'ai_interactions'] LOOP
    EXECUTE format('SELECT count(*) FROM public.%I', t) INTO n;
    seq := pg_get_serial_sequence('public.' || t, 'id');
    IF n = 0 AND seq IS NOT NULL THEN
      PERFORM setval(seq, 1, false);
      RAISE NOTICE 'contador reiniciado: %', t;
    ELSE
      RAISE NOTICE 'sin cambio: % (filas = %)', t, n;
    END IF;
  END LOOP;
END $$;

COMMIT;

-- Fuera de la transacción: recupera el espacio y actualiza las estadísticas.
VACUUM (ANALYZE) readings;
VACUUM (ANALYZE) alerts;
VACUUM (ANALYZE) devices;
VACUUM (ANALYZE) vaccine_profiles;

-- Verificación: todo en 0 salvo el catálogo de vacunas (11 perfiles de la semilla).
SELECT (SELECT count(*) FROM containers) AS containers, (SELECT count(*) FROM readings) AS readings,
       (SELECT count(*) FROM alerts) AS alerts, (SELECT count(*) FROM devices) AS devices,
       (SELECT count(*) FROM vaccine_profiles) AS vaccine_profiles;
