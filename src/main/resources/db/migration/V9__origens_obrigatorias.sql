ALTER TABLE origens_formulario DROP CONSTRAINT ck_origens_formulario_tipo;
ALTER TABLE origens_formulario ALTER COLUMN tipo TYPE VARCHAR(24);
ALTER TABLE origens_formulario ADD CONSTRAINT ck_origens_formulario_tipo
 CHECK (tipo IN ('CULTO','GI','EVENTO','BALCAO_CONEXAO'));
ALTER TABLE origens_formulario ADD COLUMN ativa BOOLEAN NOT NULL DEFAULT TRUE;
-- Falha explicitamente se houver nomes que precisam ser conciliados; não elimina registros.
CREATE UNIQUE INDEX uq_origens_formulario_tipo_nome_normalizado
 ON origens_formulario (tipo, lower(btrim(nome)));
-- Mantém registros legados intactos, mas exige origem em todo novo INSERT/UPDATE.
ALTER TABLE formularios ADD CONSTRAINT ck_formularios_origem_obrigatoria
 CHECK (origem_id IS NOT NULL) NOT VALID;
CREATE INDEX idx_formularios_importado_em ON formularios(importado_em);

DO $$ BEGIN
 IF NOT EXISTS (SELECT 1 FROM formularios WHERE origem_id IS NULL) THEN
   ALTER TABLE formularios VALIDATE CONSTRAINT ck_formularios_origem_obrigatoria;
   ALTER TABLE formularios ALTER COLUMN origem_id SET NOT NULL;
 END IF;
END $$;
