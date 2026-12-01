-- Varios roles por usuario y nuevo rol DISENADOR (banners, paneles del inicio y eventos, con aprobación del ADMIN).
--   * usuario.roles: todos los roles de la cuenta. CLIENTE solo cuando no tiene ningún rol de la tienda.
--   * usuario.rol se mantiene como rol principal (el de mayor jerarquía) para el código y las consultas anteriores.
-- Expansión compatible: un INSERT o UPDATE que solo toca rol (código anterior, scripts) completa roles por trigger.

ALTER TABLE usuario DROP CONSTRAINT usuario_rol_check;
ALTER TABLE usuario ADD CONSTRAINT usuario_rol_check CHECK (rol IN ('CLIENTE','VENDEDOR','DISENADOR','ADMIN'));

ALTER TABLE usuario ADD COLUMN roles VARCHAR(10)[];
UPDATE usuario SET roles = ARRAY[rol];
ALTER TABLE usuario ALTER COLUMN roles SET NOT NULL;
ALTER TABLE usuario ADD CONSTRAINT ck_usuario_roles CHECK (
  cardinality(roles) >= 1
  AND roles <@ ARRAY['CLIENTE','VENDEDOR','DISENADOR','ADMIN']::VARCHAR(10)[]
  AND rol = ANY(roles)
  AND (cardinality(roles) = 1 OR NOT ('CLIENTE' = ANY(roles))));

CREATE FUNCTION f_usuario_roles_por_defecto() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF NEW.roles IS NULL
     OR (TG_OP = 'UPDATE' AND NEW.rol IS DISTINCT FROM OLD.rol AND NEW.roles = OLD.roles) THEN
    NEW.roles := ARRAY[NEW.rol]::VARCHAR(10)[];
  END IF;
  RETURN NEW;
END $$;

CREATE TRIGGER tg_usuario_roles_por_defecto BEFORE INSERT OR UPDATE OF rol, roles ON usuario
  FOR EACH ROW EXECUTE FUNCTION f_usuario_roles_por_defecto();
