CREATE TABLE atendimentos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    contato_id UUID NOT NULL REFERENCES contatos (id),
    status VARCHAR(24) NOT NULL DEFAULT 'AGUARDANDO_CONTATO',
    status_primeiro_envio VARCHAR(16) NOT NULL DEFAULT 'PENDENTE',
    reserva_id UUID,
    meta_message_id TEXT,
    codigo_falha TEXT,
    criado_em TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    primeiro_envio_em TIMESTAMPTZ,
    encerrado_em TIMESTAMPTZ,

    CONSTRAINT uq_atendimentos_contato_id UNIQUE (contato_id),
    CONSTRAINT uq_atendimentos_reserva_id UNIQUE (reserva_id),
    CONSTRAINT uq_atendimentos_meta_message_id UNIQUE (meta_message_id),
    CONSTRAINT ck_atendimentos_status CHECK (status IN (
        'AGUARDANDO_CONTATO', 'AGUARDANDO_RESPOSTA', 'EM_ATENDIMENTO', 'CONCLUIDO', 'ENCERRADO'
    )),
    CONSTRAINT ck_atendimentos_status_primeiro_envio CHECK (status_primeiro_envio IN (
        'PENDENTE', 'EM_ENVIO', 'ENVIADO', 'FALHA'
    )),
    CONSTRAINT ck_atendimentos_reserva CHECK ((status_primeiro_envio <> 'PENDENTE') = (reserva_id IS NOT NULL)),
    CONSTRAINT ck_atendimentos_envio CHECK (
        ((status_primeiro_envio = 'ENVIADO') = (meta_message_id IS NOT NULL)) AND
        ((status_primeiro_envio = 'ENVIADO') = (primeiro_envio_em IS NOT NULL)) AND
        ((status_primeiro_envio = 'FALHA') = (codigo_falha IS NOT NULL))
    ),
    CONSTRAINT ck_atendimentos_encerramento CHECK (
        (status IN ('CONCLUIDO', 'ENCERRADO')) = (encerrado_em IS NOT NULL)
    )
);

CREATE INDEX idx_atendimentos_fila ON atendimentos (criado_em, id)
    WHERE status = 'AGUARDANDO_CONTATO' AND status_primeiro_envio = 'PENDENTE';

INSERT INTO atendimentos (contato_id, criado_em)
SELECT contato_id, MIN(importado_em)
FROM formularios
WHERE status_triagem = 'VINCULADO'
GROUP BY contato_id
ON CONFLICT ON CONSTRAINT uq_atendimentos_contato_id DO NOTHING;
