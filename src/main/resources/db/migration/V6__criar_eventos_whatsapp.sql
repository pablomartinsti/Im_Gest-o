CREATE TABLE eventos_whatsapp (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    meta_message_id TEXT NOT NULL,
    tipo VARCHAR(16) NOT NULL,
    ocorrido_em TIMESTAMPTZ NOT NULL,
    recebido_em TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processado_em TIMESTAMPTZ,
    telefone VARCHAR(32),
    phone_number_id VARCHAR(64),
    codigo_falha VARCHAR(20),

    CONSTRAINT ck_eventos_whatsapp_tipo CHECK (tipo IN ('ENVIADO', 'ENTREGUE', 'LIDO', 'FALHA')),
    CONSTRAINT uq_eventos_whatsapp_identidade UNIQUE (meta_message_id, tipo, ocorrido_em)
);

CREATE INDEX idx_eventos_whatsapp_pendentes ON eventos_whatsapp (meta_message_id, ocorrido_em, id)
    WHERE processado_em IS NULL;
