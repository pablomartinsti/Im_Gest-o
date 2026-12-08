ALTER TABLE formularios
    ADD COLUMN chave_importacao TEXT,
    ADD CONSTRAINT uq_formularios_chave_importacao UNIQUE (chave_importacao);
