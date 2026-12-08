ALTER TABLE origens_formulario
    ADD COLUMN tipo VARCHAR(16) NOT NULL DEFAULT 'CULTO',
    ADD CONSTRAINT ck_origens_formulario_tipo CHECK (tipo IN ('CULTO', 'GI', 'EVENTO')),
    DROP CONSTRAINT uq_origens_formulario_nome,
    ADD CONSTRAINT uq_origens_formulario_tipo_nome UNIQUE (tipo, nome);
