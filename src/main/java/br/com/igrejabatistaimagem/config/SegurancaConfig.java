package br.com.igrejabatistaimagem.config;

import java.security.SecureRandom;
import java.util.*;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.cors.*;
import br.com.igrejabatistaimagem.usuarios.repository.UsuarioRepository;

@Configuration(proxyBeanMethods = false)
public class SegurancaConfig {
    // Mantém a validação dos JWTs emitidos antes da mudança de nome do sistema.
    public static final String EMISSOR = "im-consolidacao";
    public static final String CLAIM_VERSAO_TOKEN = "ver";

    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }

    @Bean SecretKey chaveJwt(@Value("${seguranca.jwt.chave:}") String valor) {
        // Sem chave configurada: chave efêmera, útil apenas para desenvolvimento/testes.
        byte[] bytes;
        if (valor.isBlank()) { bytes = new byte[32]; new SecureRandom().nextBytes(bytes); }
        else { bytes = Base64.getDecoder().decode(valor); }
        if (bytes.length < 32) throw new IllegalStateException("JWT_SECRET_BASE64 deve ter ao menos 32 bytes.");
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
    @Bean JwtEncoder jwtEncoder(SecretKey chave) { return new NimbusJwtEncoder(new ImmutableSecret<>(chave)); }
    @Bean JwtDecoder jwtDecoder(SecretKey chave) {
        var decoder = NimbusJwtDecoder.withSecretKey(chave).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(EMISSOR),
            new JwtClaimValidator<>(JwtClaimNames.EXP, Objects::nonNull)));
        return decoder;
    }
    @Bean SecurityFilterChain seguranca(HttpSecurity http, UsuarioRepository usuarios) throws Exception {
        var integracoesN8n = PathPatternRequestMatcher.withDefaults().matcher(IntegracaoN8nConfig.CAMINHO + "/**");
        var bearer = new DefaultBearerTokenResolver();

        return http.csrf(c -> c.disable()) // API stateless, Bearer no cabeçalho; não usa cookies de autenticação.
            .cors(c -> {})
            .exceptionHandling(e -> e.authenticationEntryPoint(new org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint()))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/formularios").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/formularios/origens").permitAll()
                .requestMatchers(integracoesN8n).permitAll() // interceptor exige X-Integracao-Token
                .requestMatchers(HttpMethod.GET, "/api/v1/auth/me").hasAnyRole("ADMIN", "SECRETARIA", "USUARIO")
                .requestMatchers(HttpMethod.PATCH, "/api/v1/auth/senha").hasAnyRole("ADMIN", "SECRETARIA", "USUARIO")
                .requestMatchers(HttpMethod.PATCH, "/api/v1/formularios/origens/*/nome",
                        "/api/v1/formularios/origens/*/ativa").hasRole("ADMIN")
                .requestMatchers("/api/v1/usuarios/**").hasAnyRole("ADMIN", "SECRETARIA")
                .requestMatchers("/api/v1/**").hasAnyRole("ADMIN", "SECRETARIA")
                .anyRequest().denyAll())
            .oauth2ResourceServer(o -> o
                .bearerTokenResolver(requisicao -> integracoesN8n.matches(requisicao) ? null : bearer.resolve(requisicao))
                .jwt(c -> c.jwtAuthenticationConverter(jwt -> {
                try {
                    String sujeito = jwt.getSubject();
                    Object versao = jwt.getClaims().get(CLAIM_VERSAO_TOKEN);
                    if (sujeito == null || !(versao instanceof Integer || versao instanceof Long)) {
                        throw new IllegalArgumentException();
                    }
                    var u = usuarios.findById(UUID.fromString(sujeito)).orElseThrow();
                    if (!u.isAtivo() || ((Number) versao).longValue() != u.getVersaoToken()) {
                        throw new IllegalArgumentException();
                    }
                    return new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_" + u.getPerfil().name())), u.getId().toString());
                } catch (IllegalArgumentException | NoSuchElementException ex) {
                    throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token"));
                }
            }))).build();
    }
    @Bean CorsConfigurationSource corsConfigurationSource(@Value("${seguranca.cors.origens:}") String origens) {
        var c = new CorsConfiguration();
        c.setAllowedOrigins(Arrays.stream(origens.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList());
        c.setAllowedMethods(List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
        c.setAllowedHeaders(List.of("Authorization","Content-Type"));
        c.setExposedHeaders(List.of("Location"));
        c.setAllowCredentials(false);
        var fonte = new UrlBasedCorsConfigurationSource();
        fonte.registerCorsConfiguration("/api/**", c);
        return fonte;
    }
}
