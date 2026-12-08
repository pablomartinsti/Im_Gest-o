-- Origens confirmadas no formulário atual. Preserva cadastros já existentes.
INSERT INTO origens_formulario (nome, tipo, ordem)
VALUES
    ('Culto Celebração 09:00', 'CULTO', 1),
    ('Culto Celebração 18:00', 'CULTO', 2),
    ('Culto Melhor Idade 09:00', 'CULTO', 3),
    ('Culto English Service 20:00', 'CULTO', 4),
    ('Culto Fé 19:30', 'CULTO', 5),
    ('Culto Libertação 16:00', 'CULTO', 6),
    ('Culto Libertação 19:30', 'CULTO', 7),
    ('Culto Família 19:30', 'CULTO', 8),
    ('Culto Renovo 19:30', 'CULTO', 9),
    ('Culto Nesher 20:00', 'CULTO', 10),
    ('Culto Hype 19:00', 'CULTO', 11),
    ('Culto Teen 18:00', 'CULTO', 12),
    ('Conferência', 'CULTO', 13)
ON CONFLICT DO NOTHING;
