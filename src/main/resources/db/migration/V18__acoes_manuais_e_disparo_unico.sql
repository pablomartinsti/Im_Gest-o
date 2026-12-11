ALTER TABLE atendimentos
    ADD COLUMN iniciado_manualmente_motivo VARCHAR(500),
    ADD COLUMN finalizado_por UUID REFERENCES usuarios(id);

DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM atendimentos
        WHERE (nova_tentativa_solicitada OR nova_tentativa_solicitada_por IS NOT NULL)
          AND nova_tentativa_solicitada_em IS NULL) THEN
        RAISE EXCEPTION 'Existe solicitação legada de reenvio sem data. Regularize manualmente antes da atualização.';
    END IF;
END $$;

UPDATE tentativas_primeiro_disparo t
SET solicitada_em = a.nova_tentativa_solicitada_em,
    solicitada_por = a.nova_tentativa_solicitada_por
FROM atendimentos a
WHERE t.atendimento_id = a.id
  AND a.nova_tentativa_solicitada_em IS NOT NULL;

ALTER TABLE atendimentos DROP COLUMN nova_tentativa_solicitada,
    DROP COLUMN nova_tentativa_solicitada_em, DROP COLUMN nova_tentativa_solicitada_por;

-- Marca o bloqueio a partir desta atualização, sem inventar uma data histórica de envio.
UPDATE contatos c SET primeiro_disparo_reservado_em = CURRENT_TIMESTAMP
WHERE c.primeiro_disparo_reservado_em IS NULL AND (
    EXISTS (SELECT 1 FROM atendimentos a WHERE a.contato_id = c.id
        AND (a.status IN ('CONCLUIDO', 'ENCERRADO') OR a.iniciado_manualmente OR a.status_primeiro_envio = 'FALHA'))
    OR EXISTS (SELECT 1 FROM tentativas_primeiro_disparo t WHERE t.contato_id = c.id)
    OR EXISTS (SELECT 1 FROM formularios f WHERE f.contato_id = c.id AND f.origem_registro = 'IMPORTACAO')
);

ALTER TABLE eventos_whatsapp ADD COLUMN atendimento_id UUID REFERENCES atendimentos(id);
CREATE INDEX idx_eventos_whatsapp_atendimento_periodo ON eventos_whatsapp(atendimento_id, tipo, ocorrido_em);

UPDATE eventos_whatsapp e SET atendimento_id = t.atendimento_id
FROM tentativas_primeiro_disparo t
WHERE e.tipo <> 'RESPONDIDO' AND e.meta_message_id = t.meta_message_id;

-- Vincula respostas legadas somente quando o telefone e a janela identificam uma sessão única.
WITH candidatos AS (
    SELECT e.id, (array_agg(a.id))[1] AS atendimento_id
    FROM eventos_whatsapp e
    JOIN contatos c ON regexp_replace(e.telefone, '[^0-9]', '', 'g') = regexp_replace(c.telefone, '[^0-9]', '', 'g')
    JOIN atendimentos a ON a.contato_id = c.id
    WHERE e.tipo = 'RESPONDIDO' AND e.processado_em IS NOT NULL
      AND e.ocorrido_em >= date_trunc('second', a.criado_em)
      AND (a.encerrado_em IS NULL OR e.ocorrido_em <= a.encerrado_em)
      AND a.primeira_resposta_em IS NOT NULL
    GROUP BY e.id HAVING count(*) = 1
)
UPDATE eventos_whatsapp e SET atendimento_id = c.atendimento_id FROM candidatos c WHERE e.id = c.id;
