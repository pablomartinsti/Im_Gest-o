ALTER TABLE atendimentos
    ADD COLUMN primeira_resposta_em TIMESTAMPTZ;

ALTER TABLE eventos_whatsapp
    DROP CONSTRAINT ck_eventos_whatsapp_tipo,
    ADD CONSTRAINT ck_eventos_whatsapp_tipo CHECK (
        tipo IN (
            'ENVIADO',
            'ENTREGUE',
            'LIDO',
            'FALHA',
            'RESPONDIDO'
        )
    );