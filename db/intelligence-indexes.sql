-- Ejecutar fuera de una transacción: CONCURRENTLY permite mantener escrituras IoT.
-- Índices para los listados Top100 ordenados por created_at, globales y por termo.
SET lock_timeout = '5s';
SET statement_timeout = '2min';
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_incidents_contenedor_created ON public.incidents (contenedor, created_at);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_incidents_created ON public.incidents (created_at);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_reports_contenedor_created ON public.reports (contenedor, created_at);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_reports_created ON public.reports (created_at);
-- Verificación: los cuatro índices deben mostrar indisvalid = true.
SELECT c.relname, i.indisvalid FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid
WHERE c.relname IN ('idx_incidents_contenedor_created', 'idx_incidents_created',
                   'idx_reports_contenedor_created', 'idx_reports_created');
-- Reversión (solo estos índices nuevos; quitar también las anotaciones JPA):
-- DROP INDEX CONCURRENTLY IF EXISTS public.idx_incidents_contenedor_created;
-- DROP INDEX CONCURRENTLY IF EXISTS public.idx_incidents_created;
-- DROP INDEX CONCURRENTLY IF EXISTS public.idx_reports_contenedor_created;
-- DROP INDEX CONCURRENTLY IF EXISTS public.idx_reports_created;
