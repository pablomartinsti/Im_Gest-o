LOCK TABLE usuarios IN SHARE MODE;

DO $$
DECLARE
    quantidade_admins bigint;
BEGIN
    SELECT count(*) INTO quantidade_admins FROM usuarios WHERE perfil = 'ADMIN';
    IF quantidade_admins > 1 THEN
        RAISE EXCEPTION 'Foram encontradas % contas ADMIN. A V14 exige uma única conta ADMIN.', quantidade_admins
            USING HINT = 'Nenhuma conta foi excluída. Faça backup e siga o procedimento de reconciliação da documentação.';
    END IF;
END;
$$;

CREATE UNIQUE INDEX uq_usuarios_admin_unico
    ON usuarios (perfil)
    WHERE perfil = 'ADMIN';
