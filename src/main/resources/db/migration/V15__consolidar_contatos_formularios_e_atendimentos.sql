ALTER TABLE contatos
    ADD COLUMN autorizacao_contato BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN origem_cadastro VARCHAR(16) NOT NULL DEFAULT 'LEGADO',
    ADD COLUMN primeiro_disparo_reservado_em TIMESTAMPTZ;

ALTER TABLE contatos
    ADD CONSTRAINT ck_contatos_origem_cadastro
        CHECK (origem_cadastro IN ('FORMULARIO', 'IMPORTACAO', 'MANUAL', 'LEGADO'));

ALTER TABLE formularios
    ADD COLUMN atendimento_id UUID,
    ADD COLUMN recorrente BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN tipo_decisao VARCHAR(16),
    ADD COLUMN autorizacao_contato BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN origem_registro VARCHAR(16) NOT NULL DEFAULT 'LEGADO',
    ADD COLUMN dados_corrigidos JSONB;

ALTER TABLE formularios
    ADD CONSTRAINT ck_formularios_origem_registro
        CHECK (origem_registro IN ('FORMULARIO', 'IMPORTACAO', 'LEGADO'));

ALTER TABLE formularios
    DROP CONSTRAINT ck_formularios_status_triagem,
    ADD CONSTRAINT ck_formularios_status_triagem CHECK (status_triagem IN (
        'PENDENTE', 'VINCULADO', 'DADOS_INSUFICIENTES', 'NUMERO_INCORRETO',
        'TELEFONE_EM_USO', 'DECISAO_AUSENTE', 'DECISAO_INVALIDA'
    ));

UPDATE formularios
SET tipo_decisao = CASE
    WHEN translate(lower(coalesce(dados_originais ->> 'Conversão ou Reconciliação', '')),
            'áàâãéêíóôõúç', 'aaaaeeiooouc') LIKE '%convers%' THEN 'CONVERSAO'
    WHEN translate(lower(coalesce(dados_originais ->> 'Conversão ou Reconciliação', '')),
            'áàâãéêíóôõúç', 'aaaaeeiooouc') LIKE '%reconcil%' THEN 'RECONCILIACAO'
    ELSE NULL
END;

ALTER TABLE formularios
    ADD CONSTRAINT ck_formularios_tipo_decisao
        CHECK (tipo_decisao IS NULL OR tipo_decisao IN ('CONVERSAO', 'RECONCILIACAO'));

ALTER TABLE atendimentos
    DROP CONSTRAINT uq_atendimentos_contato_id,
    ADD COLUMN iniciado_manualmente BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN iniciado_manualmente_em TIMESTAMPTZ,
    ADD COLUMN iniciado_manualmente_por UUID REFERENCES usuarios(id),
    ADD COLUMN nova_tentativa_solicitada BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN nova_tentativa_solicitada_em TIMESTAMPTZ,
    ADD COLUMN nova_tentativa_solicitada_por UUID REFERENCES usuarios(id);

UPDATE formularios f
SET atendimento_id = a.id
FROM atendimentos a
WHERE f.contato_id = a.contato_id;

ALTER TABLE atendimentos
    ADD CONSTRAINT uq_atendimentos_id_contato UNIQUE (id, contato_id);

ALTER TABLE formularios
    ADD CONSTRAINT fk_formularios_atendimento
        FOREIGN KEY (atendimento_id, contato_id) REFERENCES atendimentos(id, contato_id);

CREATE INDEX idx_formularios_atendimento_id ON formularios(atendimento_id);
CREATE INDEX idx_atendimentos_contato_criado ON atendimentos(contato_id, criado_em DESC, id DESC);
CREATE UNIQUE INDEX uq_atendimentos_contato_ativo
    ON atendimentos(contato_id)
    WHERE status NOT IN ('CONCLUIDO', 'ENCERRADO');

ALTER TABLE eventos_whatsapp
    ADD COLUMN descricao_falha_original TEXT,
    ADD COLUMN descricao_falha_simplificada TEXT,
    ADD COLUMN categoria_falha VARCHAR(24),
    ADD COLUMN falhou_em TIMESTAMPTZ;

ALTER TABLE eventos_whatsapp
    ADD CONSTRAINT ck_eventos_whatsapp_categoria_falha
        CHECK (categoria_falha IS NULL OR categoria_falha IN ('DESTINATARIO', 'INTEGRACAO', 'DESCONHECIDA'));

CREATE TABLE historico_correcao_contato (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    contato_id UUID NOT NULL REFERENCES contatos(id),
    dados_anteriores JSONB NOT NULL,
    dados_novos JSONB NOT NULL,
    responsavel_id UUID NOT NULL REFERENCES usuarios(id),
    alterado_em TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_historico_correcao_contato_data
    ON historico_correcao_contato(contato_id, alterado_em DESC);

CREATE TABLE historico_correcao_formulario (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    formulario_id UUID NOT NULL REFERENCES formularios(id),
    dados_anteriores JSONB NOT NULL,
    dados_novos JSONB NOT NULL,
    responsavel_id UUID NOT NULL REFERENCES usuarios(id),
    alterado_em TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_historico_correcao_formulario_data
    ON historico_correcao_formulario(formulario_id, alterado_em DESC);

CREATE TABLE tentativas_primeiro_disparo (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    contato_id UUID NOT NULL REFERENCES contatos(id),
    atendimento_id UUID NOT NULL REFERENCES atendimentos(id),
    reserva_id UUID NOT NULL UNIQUE,
    meta_message_id TEXT UNIQUE,
    status VARCHAR(16) NOT NULL,
    codigo_falha TEXT,
    descricao_falha_original TEXT,
    descricao_falha_simplificada TEXT,
    categoria_falha VARCHAR(24),
    solicitada_em TIMESTAMPTZ,
    solicitada_por UUID REFERENCES usuarios(id),
    iniciado_em TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    concluido_em TIMESTAMPTZ,
    falhou_em TIMESTAMPTZ,
    ultimo_evento_em TIMESTAMPTZ,
    CONSTRAINT ck_tentativa_primeiro_disparo_status
        CHECK (status IN ('EM_ENVIO', 'ACEITO', 'ENVIADO', 'ENTREGUE', 'LIDO', 'FALHA')),
    CONSTRAINT ck_tentativa_primeiro_disparo_categoria
        CHECK (categoria_falha IS NULL OR categoria_falha IN ('DESTINATARIO', 'INTEGRACAO', 'DESCONHECIDA'))
);

CREATE INDEX idx_tentativas_primeiro_disparo_contato
    ON tentativas_primeiro_disparo(contato_id, iniciado_em, id);

INSERT INTO tentativas_primeiro_disparo (
    contato_id, atendimento_id, reserva_id, meta_message_id, status, codigo_falha,
    iniciado_em, concluido_em, falhou_em
)
SELECT a.contato_id, a.id, a.reserva_id, a.meta_message_id, a.status_primeiro_envio,
       a.codigo_falha, a.criado_em, a.aceito_em,
       CASE WHEN a.status_primeiro_envio = 'FALHA' THEN a.atualizado_em END
FROM atendimentos a
WHERE a.reserva_id IS NOT NULL;
