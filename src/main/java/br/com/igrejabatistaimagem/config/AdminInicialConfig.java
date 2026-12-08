package br.com.igrejabatistaimagem.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import br.com.igrejabatistaimagem.usuarios.service.UsuarioService;

@Configuration(proxyBeanMethods = false)
public class AdminInicialConfig {

    @Bean
    ApplicationRunner adminInicial(UsuarioService servico,
            @Value("${seguranca.admin.email:}") String email,
            @Value("${seguranca.admin.senha:}") String senha) {
        return args -> servico.criarAdministradorInicial(email, senha);
    }
}
