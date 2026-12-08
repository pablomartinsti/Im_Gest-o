CREATE TABLE origens_formulario (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    nome TEXT NOT NULL,
    ordem INTEGER NOT NULL,

    CONSTRAINT uq_origens_formulario_nome UNIQUE (nome),
    CONSTRAINT ck_origens_formulario_nome CHECK (btrim(nome) <> ''),
    CONSTRAINT ck_origens_formulario_ordem CHECK (ordem >= 0)
);

ALTER TABLE formularios
    ADD COLUMN origem_id UUID,
    ADD CONSTRAINT fk_formularios_origem
        FOREIGN KEY (origem_id) REFERENCES origens_formulario (id);

CREATE INDEX idx_formularios_origem_id ON formularios (origem_id);
