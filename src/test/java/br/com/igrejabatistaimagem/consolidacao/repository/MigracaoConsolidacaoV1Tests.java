package br.com.igrejabatistaimagem.consolidacao.repository;

import static org.assertj.core.api.Assertions.*;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

class MigracaoConsolidacaoV1Tests {
    @Test
    void devePreservarRegistrosEAdminRemoverDadosObsoletosEArquivarReenvioLegado() {
        try (var postgres = new PostgreSQLContainer("postgres:17.12")) {
            postgres.start();
            var ds = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            Flyway.configure().dataSource(ds).target("15").load().migrate();
            var jdbc = JdbcClient.create(ds);
            UUID admin = UUID.randomUUID(), contato = UUID.randomUUID(), atendimento = UUID.randomUUID(), formulario = UUID.randomUUID();
            jdbc.sql("INSERT INTO usuarios (id,nome,email,senha_hash,perfil) VALUES (:id,'Administrador','admin@example.test','hash-fixture-preservar','ADMIN')")
                    .param("id", admin).update();
            UUID origem = jdbc.sql("SELECT id FROM origens_formulario WHERE tipo='CULTO' ORDER BY ordem LIMIT 1").query(UUID.class).single();
            jdbc.sql("INSERT INTO contatos (id,nome,telefone,idade,bairro,autorizacao_contato) VALUES (:id,'Ana','+5511961234567',25,'Centro',true)")
                    .param("id", contato).update();
            jdbc.sql("""
                    INSERT INTO atendimentos (id,contato_id,nova_tentativa_solicitada,nova_tentativa_solicitada_em,nova_tentativa_solicitada_por)
                    VALUES (:id,:contato,true,'2026-10-10T15:00:00Z',:admin)
                    """).param("id", atendimento).param("contato", contato).param("admin", admin).update();
            jdbc.sql("""
                    INSERT INTO formularios (id,dados_originais,origem_id,origem_registro,contato_id,atendimento_id,status_triagem)
                    VALUES (:id,'{"Nome":"Ana","Telefone":"+5511961234567","idade":25,"bairro":"Centro","Gênero":"X","CPF":"ignorar"}',
                        :origem,'IMPORTACAO',:contato,:atendimento,'VINCULADO')
                    """).param("id", formulario).param("origem", origem).param("contato", contato).param("atendimento", atendimento).update();
            jdbc.sql("""
                    INSERT INTO historico_correcao_contato (contato_id,dados_anteriores,dados_novos,responsavel_id)
                    VALUES (:contato,'{"nome":"Ana","idade":25,"extra":{"bairro":"Centro"}}','{"nome":"Ana","genero":"X"}',:admin)
                    """).param("contato", contato).param("admin", admin).update();
            jdbc.sql("""
                    INSERT INTO tentativas_primeiro_disparo (contato_id,atendimento_id,reserva_id,status)
                    VALUES (:contato,:atendimento,gen_random_uuid(),'FALHA')
                    """).param("contato", contato).param("atendimento", atendimento).update();

            var flyway = Flyway.configure().dataSource(ds).load();
            flyway.migrate();
            flyway.validate();
            assertThat(flyway.info().current().getVersion().toString()).isEqualTo("18");
            assertThat(jdbc.sql("SELECT senha_hash FROM usuarios WHERE id=:id").param("id", admin).query(String.class).single())
                    .isEqualTo("hash-fixture-preservar");
            assertThat(jdbc.sql("SELECT count(*) FROM contatos WHERE id=:id").param("id", contato).query(Long.class).single()).isEqualTo(1);
            assertThat(jdbc.sql("SELECT count(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='contatos' AND column_name IN ('idade','bairro')")
                    .query(Long.class).single()).isZero();
            assertThat(jdbc.sql("SELECT dados_originais::text FROM formularios WHERE id=:id").param("id", formulario).query(String.class).single())
                    .contains("Ana", "Telefone").doesNotContain("idade", "bairro", "Gênero", "CPF");
            assertThat(jdbc.sql("SELECT dados_anteriores::text || dados_novos::text FROM historico_correcao_contato").query(String.class).single())
                    .doesNotContain("idade", "bairro", "genero");
            assertThat(jdbc.sql("SELECT solicitada_em FROM tentativas_primeiro_disparo WHERE atendimento_id=:id")
                    .param("id", atendimento).query(java.time.OffsetDateTime.class).single())
                    .isEqualTo(java.time.OffsetDateTime.parse("2026-10-10T15:00:00Z"));
            assertThat(jdbc.sql("SELECT solicitada_por FROM tentativas_primeiro_disparo WHERE atendimento_id=:id")
                    .param("id", atendimento).query(UUID.class).single()).isEqualTo(admin);
            assertThat(jdbc.sql("SELECT count(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='atendimentos' AND column_name LIKE 'nova_tentativa%'")
                    .query(Long.class).single()).isZero();
            assertThat(jdbc.sql("SELECT count(*) FROM origens_formulario WHERE tipo='CULTO' AND lower(nome)='social'").query(Long.class).single()).isEqualTo(1);
            assertThat(jdbc.sql("SELECT is_nullable FROM information_schema.columns WHERE table_schema='public' AND table_name='formularios' AND column_name='origem_id'")
                    .query(String.class).single()).isEqualTo("NO");
        }
    }

    @Test
    void deveInterromperSemApagarFormularioLegadoSemOrigem() {
        try (var postgres = new PostgreSQLContainer("postgres:17.12")) {
            postgres.start();
            var ds = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            Flyway.configure().dataSource(ds).target("15").load().migrate();
            var jdbc = JdbcClient.create(ds);
            jdbc.sql("ALTER TABLE formularios DROP CONSTRAINT ck_formularios_origem_obrigatoria").update();
            jdbc.sql("ALTER TABLE formularios ALTER COLUMN origem_id DROP NOT NULL").update();
            UUID id = UUID.randomUUID();
            jdbc.sql("INSERT INTO formularios (id,dados_originais) VALUES (:id,'{}')").param("id", id).update();
            assertThatThrownBy(() -> Flyway.configure().dataSource(ds).load().migrate())
                    .isInstanceOf(FlywayException.class).hasMessageContaining("formulários sem origem");
            assertThat(jdbc.sql("SELECT count(*) FROM formularios WHERE id=:id AND origem_id IS NULL")
                    .param("id", id).query(Long.class).single()).isEqualTo(1);
        }
    }
}
