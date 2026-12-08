CREATE TABLE contatos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    nome TEXT NOT NULL,
    telefone VARCHAR(16) NOT NULL,
    idade SMALLINT,
    bairro TEXT,
    criado_em TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT ck_contatos_nome CHECK (btrim(nome) <> ''),
    CONSTRAINT ck_contatos_telefone_formato
        CHECK (telefone ~ '^[+][1-9][0-9]{1,14}$'),
    CONSTRAINT uq_contatos_telefone UNIQUE (telefone),
    CONSTRAINT ck_contatos_idade CHECK (idade >= 0)
);

CREATE TABLE formularios (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    dados_originais JSONB NOT NULL,
    status_triagem VARCHAR(24) NOT NULL DEFAULT 'PENDENTE',
    contato_id UUID REFERENCES contatos (id),
    importado_em TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT ck_formularios_dados_originais
        CHECK (jsonb_typeof(dados_originais) = 'object'),
    CONSTRAINT ck_formularios_status_triagem CHECK (status_triagem IN (
        'PENDENTE',
        'VINCULADO',
        'DADOS_INSUFICIENTES',
        'NUMERO_INCORRETO',
        'TELEFONE_EM_USO'
    )),
    CONSTRAINT ck_formularios_vinculo
        CHECK ((status_triagem = 'VINCULADO') = (contato_id IS NOT NULL))
);

CREATE INDEX idx_formularios_contato_id ON formularios (contato_id);
