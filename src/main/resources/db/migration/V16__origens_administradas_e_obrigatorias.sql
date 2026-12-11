-- Não atribui uma origem arbitrária aos registros legados.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM formularios WHERE origem_id IS NULL) THEN
        RAISE EXCEPTION 'Existem formulários sem origem. Regularize-os manualmente antes da atualização.';
    END IF;
END;
$$;

ALTER TABLE formularios ALTER COLUMN origem_id SET NOT NULL;

WITH catalogo(nome, ordem) AS (VALUES
    ('Culto Celebração 09:00', 1), ('Culto Celebração 18:00', 2),
    ('Culto Melhor Idade 09:00', 3), ('Culto English Service 20:00', 4),
    ('Culto Fé 19:30', 5), ('Culto Libertação 16:00', 6),
    ('Culto Libertação 19:30', 7), ('Culto Família 19:30', 8),
    ('Culto Renovo 19:30', 9), ('Culto Nesher 20:00', 10),
    ('Culto Hype 19:00', 11), ('Culto Teen 18:00', 12), ('Conferência', 13), ('Social', 14)
)
INSERT INTO origens_formulario (nome, tipo, ordem)
SELECT c.nome, 'CULTO', c.ordem FROM catalogo c
WHERE NOT EXISTS (
    SELECT 1 FROM origens_formulario o WHERE o.tipo = 'CULTO'
      AND regexp_replace(translate(lower(btrim(o.nome)), 'áàâãéêíóôõúç', 'aaaaeeiooouc'), '\s+', ' ', 'g')
        = regexp_replace(translate(lower(btrim(c.nome)), 'áàâãéêíóôõúç', 'aaaaeeiooouc'), '\s+', ' ', 'g')
)
ON CONFLICT DO NOTHING;
