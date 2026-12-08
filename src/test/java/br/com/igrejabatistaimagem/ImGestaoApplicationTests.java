package br.com.igrejabatistaimagem;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

import br.com.igrejabatistaimagem.config.PostgreSqlTesteConfig;

@SpringBootTest(properties={"seguranca.admin.email=admin.fixture@example.test", "seguranca.admin.senha=Senha-Fixture-123!", "integracoes.whatsapp.phone-number-id="})
@AutoConfigureMockMvc(addFilters = false)
@Import(PostgreSqlTesteConfig.class)
class ImGestaoApplicationTests {

	@Test
	void deveCarregarContextoComPostgreSql() {
	}

}
