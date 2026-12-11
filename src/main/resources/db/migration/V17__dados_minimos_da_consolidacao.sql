ALTER TABLE contatos DROP COLUMN idade, DROP COLUMN bairro;
ALTER TABLE formularios ADD COLUMN data_original TIMESTAMPTZ;
-- Datas originais desconhecidas de registros legados permanecem NULL.
UPDATE formularios SET data_original = importado_em WHERE origem_registro = 'FORMULARIO';
CREATE FUNCTION public.im_v17_data_original_iso(valor TEXT) RETURNS TIMESTAMPTZ
LANGUAGE plpgsql IMMUTABLE AS $$
BEGIN
    -- Só converte valores legados inequívocos com fuso explícito.
    IF valor ~ '^\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}:\d{2})$' THEN
        RETURN valor::timestamptz;
    END IF;
    RETURN NULL;
EXCEPTION WHEN invalid_datetime_format OR datetime_field_overflow THEN RETURN NULL;
END;
$$;
UPDATE formularios SET data_original = public.im_v17_data_original_iso(dados_originais ->> 'Submission Date')
WHERE origem_registro = 'IMPORTACAO';
DROP FUNCTION public.im_v17_data_original_iso(TEXT);
CREATE INDEX idx_formularios_data_referencia ON formularios((coalesce(data_original, importado_em)), origem_id);

-- Funções limitadas a esta migration, removidas ao final.
CREATE FUNCTION public.im_v17_limpar_json(valor JSONB) RETURNS JSONB
LANGUAGE plpgsql IMMUTABLE AS $$
DECLARE resultado JSONB;
BEGIN
    IF valor IS NULL THEN RETURN NULL; END IF;
    IF jsonb_typeof(valor) = 'object' THEN
        SELECT coalesce(jsonb_object_agg(e.key, public.im_v17_limpar_json(e.value)), '{}'::jsonb)
        INTO resultado FROM jsonb_each(valor) e
        WHERE regexp_replace(translate(lower(e.key), 'áàâãéêíóôõúç', 'aaaaeeiooouc'), '[^a-z0-9]', '', 'g')
          NOT IN ('idade', 'bairro', 'genero', 'gender', 'age', 'neighborhood', 'sexo',
            'qualasuaidade', 'qualeasuaidade', 'qualaidadedovisitante', 
            'bairroondemora', 'qualoseubairro', 'qualeoseubairro', 'qualobairrodovisitante');
        RETURN resultado;
    ELSIF jsonb_typeof(valor) = 'array' THEN
        SELECT coalesce(jsonb_agg(public.im_v17_limpar_json(e.value) ORDER BY e.ord), '[]'::jsonb)
        INTO resultado FROM jsonb_array_elements(valor) WITH ORDINALITY e(value, ord);
        RETURN resultado;
    END IF;
    RETURN valor;
END;
$$;

CREATE FUNCTION public.im_v17_filtrar_importacao(valor JSONB) RETURNS JSONB
LANGUAGE sql IMMUTABLE AS $$
    SELECT CASE WHEN valor IS NULL THEN NULL ELSE coalesce((
        SELECT jsonb_object_agg(e.key, public.im_v17_limpar_json(e.value))
        FROM jsonb_each(valor) e
        WHERE regexp_replace(translate(lower(e.key), 'áàâãéêíóôõúç', 'aaaaeeiooouc'), '[^a-z0-9]', '', 'g') IN (
            'submissiondate', 'submissionid', 'qualculto', 'nomeesobrenome', 'telefonewhats',
            'enovoconvertidoourenconciliacao', 'enovoconvertidooureconciliacao',
            -- Aliases legados necessários à correção e evidências de autorização já registradas.
            'nome', 'nomecompleto', 'nomedapessoa', 'nomecompletodapessoa', 'name', 'fullname',
            'qualseunome', 'qualoseunome', 'qualeoseunome', 'qualseunomecompleto', 'qualoseunomecompleto',
            'qualeoseunomecompleto', 'telefone', 'telefonecomddd', 'numerodetelefone', 'celular', 'celularcomddd',
            'numerodecelular', 'whatsapp', 'whatsappcomddd', 'numerodowhatsapp', 'numerodewhatsapp', 'phone',
            'phonenumber', 'telefonewhatsapp', 'qualseutelefone', 'qualoseutelefone', 'qualeoseutelefone',
            'qualoseunumerodetelefone', 'qualeoseunumerodetelefone', 'qualoseucelular', 'qualeoseucelular',
            'qualoseuwhatsapp', 'qualeoseuwhatsapp', 'qualoseunumerodewhatsapp', 'qualeoseunumerodewhatsapp',
            'qualoseunumerodowhatsapp', 'qualeoseunumerodowhatsapp', 'conversaooureconciliacao', 'decisao',
            'tipodedecisao', 'id', 'iddaresposta', 'identificadordaresposta',
            'responseid', 'origem', 'origemid', 'tipodeorigem', 'tipodecisao', 'contatoid', 'atendimentoid',
            'autorizacaocontato', 'autorizacaoparacontato', 'autorizocontato', 'consentimentoparacontato'
        )
    ), '{}'::jsonb) END;
$$;

UPDATE formularios SET
    dados_originais = CASE WHEN origem_registro = 'IMPORTACAO'
        THEN public.im_v17_filtrar_importacao(dados_originais) ELSE public.im_v17_limpar_json(dados_originais) END,
    dados_corrigidos = CASE WHEN origem_registro = 'IMPORTACAO'
        THEN public.im_v17_filtrar_importacao(dados_corrigidos) ELSE public.im_v17_limpar_json(dados_corrigidos) END;

UPDATE historico_correcao_formulario h SET
    dados_anteriores = CASE WHEN f.origem_registro = 'IMPORTACAO' THEN public.im_v17_filtrar_importacao(h.dados_anteriores)
        ELSE public.im_v17_limpar_json(h.dados_anteriores) END,
    dados_novos = CASE WHEN f.origem_registro = 'IMPORTACAO' THEN public.im_v17_filtrar_importacao(h.dados_novos)
        ELSE public.im_v17_limpar_json(h.dados_novos) END
FROM formularios f WHERE f.id = h.formulario_id;

UPDATE historico_correcao_contato SET
    dados_anteriores = public.im_v17_limpar_json(dados_anteriores), dados_novos = public.im_v17_limpar_json(dados_novos);

DROP FUNCTION public.im_v17_filtrar_importacao(JSONB);
DROP FUNCTION public.im_v17_limpar_json(JSONB);
