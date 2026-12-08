ALTER TABLE atendimentos
    ADD COLUMN aceito_em TIMESTAMPTZ,
    ADD COLUMN primeira_entrega_em TIMESTAMPTZ,
    ADD COLUMN primeira_leitura_em TIMESTAMPTZ,
    DROP CONSTRAINT ck_atendimentos_status,
    DROP CONSTRAINT ck_atendimentos_status_primeiro_envio,
    DROP CONSTRAINT ck_atendimentos_envio;

UPDATE atendimentos
SET status_primeiro_envio = 'ACEITO',
    aceito_em = primeiro_envio_em,
    primeiro_envio_em = NULL
WHERE status_primeiro_envio = 'ENVIADO';

ALTER TABLE atendimentos
    ADD CONSTRAINT ck_atendimentos_status CHECK (status IN (
        'AGUARDANDO_CONTATO', 'AGUARDANDO_ENTREGA', 'AGUARDANDO_RESPOSTA',
        'EM_ATENDIMENTO', 'CONCLUIDO', 'ENCERRADO'
    )),
    ADD CONSTRAINT ck_atendimentos_status_primeiro_envio CHECK (status_primeiro_envio IN (
        'PENDENTE', 'EM_ENVIO', 'ACEITO', 'ENVIADO', 'ENTREGUE', 'LIDO', 'FALHA'
    )),
    ADD CONSTRAINT ck_atendimentos_envio CHECK (
        ((meta_message_id IS NOT NULL) = (aceito_em IS NOT NULL))
        AND (status_primeiro_envio NOT IN ('PENDENTE', 'EM_ENVIO') OR meta_message_id IS NULL)
        AND (status_primeiro_envio NOT IN ('ACEITO', 'ENVIADO', 'ENTREGUE', 'LIDO') OR meta_message_id IS NOT NULL)
        AND (status_primeiro_envio = 'FALHA' OR codigo_falha IS NULL)
        AND (status_primeiro_envio <> 'FALHA' OR meta_message_id IS NOT NULL OR codigo_falha IS NOT NULL)
        AND (primeiro_envio_em IS NULL OR meta_message_id IS NOT NULL)
        AND (status_primeiro_envio <> 'ENVIADO' OR primeiro_envio_em IS NOT NULL)
        AND (status_primeiro_envio <> 'ENTREGUE' OR primeira_entrega_em IS NOT NULL)
        AND (primeira_entrega_em IS NULL OR status_primeiro_envio IN ('ENTREGUE', 'LIDO'))
        AND ((primeira_leitura_em IS NOT NULL) = (status_primeiro_envio = 'LIDO'))
    );
