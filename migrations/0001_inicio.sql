-- Datos internos de la app (versión, claves VAPID de los avisos, etc.).
-- Nunca guarda contraseñas, tokens de bancos ni claves privadas de Enable Banking.
CREATE TABLE app_meta (
  key TEXT PRIMARY KEY,
  value TEXT NOT NULL,
  updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now'))
) STRICT;
