package br.com.igrejabatistaimagem.usuarios.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

class MigracaoPerfisUsuariosTests {

    @Test
    void devePreservarContasDaV12EAceitarApenasPerfisValidosNaV13() {
        try (var postgres = new PostgreSQLContainer("postgres:17.12")) {
            postgres.start();
            var conexao = new DriverManagerDataSource(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            Flyway.configure().dataSource(conexao).target("12").load().migrate();

            var jdbc = JdbcClient.create(conexao);
            UUID adminId = inserirConta(jdbc, "admin@example.test", "ADMIN");
            UUID secretariaId = inserirConta(jdbc, "secretaria@example.test", "SECRETARIA");

            Flyway.configure().dataSource(conexao).target("13").load().migrate();

            assertThat(buscarPerfil(jdbc, adminId)).isEqualTo("ADMIN");
            assertThat(buscarPerfil(jdbc, secretariaId)).isEqualTo("SECRETARIA");
            assertThat(buscarPerfil(jdbc, inserirConta(jdbc, "usuario@example.test", "USUARIO"))).isEqualTo("USUARIO");
            assertThatThrownBy(() -> inserirConta(jdbc, "invalido@example.test", "INEXISTENTE"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Test
    void deveSinalizarAdminsDuplicadosNaV14EPreservarAsContas() {
        try (var postgres = new PostgreSQLContainer("postgres:17.12")) {
            postgres.start();
            var conexao = new DriverManagerDataSource(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            Flyway.configure().dataSource(conexao).target("13").load().migrate();

            var jdbc = JdbcClient.create(conexao);
            UUID adminId = inserirConta(jdbc, "admin.manter@example.test", "ADMIN");
            UUID outroAdminId = inserirConta(jdbc, "admin.legado@example.test", "ADMIN");
            jdbc.sql("UPDATE usuarios SET ativo = false WHERE id = :id").param("id", outroAdminId).update();
            var flyway = Flyway.configure().dataSource(conexao).target("14").load();

            assertThatThrownBy(flyway::migrate)
                    .isInstanceOf(FlywayException.class)
                    .hasMessageContaining("Foram encontradas 2 contas ADMIN");
            assertThat(buscarPerfil(jdbc, adminId)).isEqualTo("ADMIN");
            assertThat(buscarPerfil(jdbc, outroAdminId)).isEqualTo("ADMIN");

            jdbc.sql("UPDATE usuarios SET perfil = 'SECRETARIA', versao_token = versao_token + 1 WHERE id = :id")
                    .param("id", outroAdminId).update();
            jdbc.sql("UPDATE usuarios SET ativo = false WHERE id = :id").param("id", adminId).update();
            flyway.migrate();

            assertThat(buscarPerfil(jdbc, adminId)).isEqualTo("ADMIN");
            assertThat(buscarPerfil(jdbc, outroAdminId)).isEqualTo("SECRETARIA");
            assertThatThrownBy(() -> inserirConta(jdbc, "segundo.admin@example.test", "ADMIN"))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> jdbc.sql("UPDATE usuarios SET perfil = 'ADMIN' WHERE id = :id")
                    .param("id", outroAdminId).update())
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThat(buscarPerfil(jdbc, inserirConta(jdbc, "usuario@example.test", "USUARIO"))).isEqualTo("USUARIO");
        }
    }

    private static UUID inserirConta(JdbcClient jdbc, String email, String perfil) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO usuarios (id, nome, email, senha_hash, perfil)
                VALUES (:id, 'Conta de teste', :email, 'hash-ficticio', :perfil)
                """)
                .param("id", id)
                .param("email", email)
                .param("perfil", perfil)
                .update();
        return id;
    }

    private static String buscarPerfil(JdbcClient jdbc, UUID id) {
        return jdbc.sql("SELECT perfil FROM usuarios WHERE id = :id")
                .param("id", id)
                .query(String.class)
                .single();
    }
}
