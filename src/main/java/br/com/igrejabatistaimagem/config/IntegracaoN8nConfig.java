package br.com.igrejabatistaimagem.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
public class IntegracaoN8nConfig implements WebMvcConfigurer {

    public static final String CAMINHO = "/api/v1/integracoes/n8n";
    private static final String CABECALHO_TOKEN = "X-Integracao-Token";

    private final byte[] tokenConfigurado;

    public IntegracaoN8nConfig(@Value("${integracoes.n8n.token}") String token) {
        this.tokenConfigurado = token.strip().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest requisicao, HttpServletResponse resposta, Object handler) {
                String token = requisicao.getHeader(CABECALHO_TOKEN);
                if (tokenConfigurado.length == 0 || token == null
                        || !MessageDigest.isEqual(tokenConfigurado, token.getBytes(StandardCharsets.UTF_8))) {
                    throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credencial de integração inválida.");
                }
                return true;
            }
        }).addPathPatterns(CAMINHO + "/**");
    }
}
