ALTER TABLE atendimentos ADD COLUMN motivo_finalizacao VARCHAR(500);
ALTER TABLE atendimentos ADD CONSTRAINT ck_atendimentos_motivo_finalizacao
 CHECK (motivo_finalizacao IS NULL OR (encerrado_em IS NOT NULL AND btrim(motivo_finalizacao) <> ''));
