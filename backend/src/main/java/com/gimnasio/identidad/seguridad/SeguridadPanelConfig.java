package com.gimnasio.identidad.seguridad;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.savedrequest.NullRequestCache;

import com.gimnasio.plataforma.ContextoPanel;

/**
 * Seguridad del panel de la plataforma (ADR-0003): una cadena de filtros aparte, que solo atiende los requests
 * del dominio del panel.
 *
 * <p><b>Por qué una cadena aparte y no más reglas en la de los gimnasios:</b> así cada dominio tiene una lista
 * corta y explícita de lo que se puede hacer, y todo lo demás se deniega. En el panel solo existen
 * {@code /api/panel/**}; un endpoint de gimnasio pedido en el dominio del panel no llega nunca al controlador.
 * Y al revés: la cadena de los gimnasios deniega {@code /api/panel/**}.</p>
 *
 * <p>{@code @Order(1)}: Spring Security prueba las cadenas en orden y usa la primera cuyo {@code securityMatcher}
 * coincide. Esta coincide solo en el contexto del panel; el resto de los requests sigue a la cadena de los
 * gimnasios ({@code @Order(2)}).</p>
 */
@Configuration(proxyBeanMethods = false)
class SeguridadPanelConfig {

    @Bean
    @Order(1)
    SecurityFilterChain cadenaDelPanel(HttpSecurity http, CookieCsrfTokenRepository tokensCsrf,
            SecurityContextRepository contextos, Clock reloj, PropiedadesSeguridad propiedades) throws Exception {
        http
                .securityMatcher(request -> ContextoPanel.enPanel())
                .authorizeHttpRequests(permisos -> permisos
                        .requestMatchers(HttpMethod.GET, "/api/panel/sesion/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/panel/sesion/ingresar").permitAll()
                        // Elegir la contraseña de una cuenta invitada al panel: público, pero exige el token.
                        .requestMatchers(HttpMethod.POST, "/api/panel/bienvenida/abrir", "/api/panel/bienvenida/aceptar").permitAll()
                        // Caddy pregunta si puede sacarle certificado HTTPS a un dominio (ADR-0011). Público: solo dice
                        // si un dominio es de un gimnasio, y el Caddyfile no lo deja llegar desde internet.
                        .requestMatchers(HttpMethod.GET, "/api/panel/tls/permitido").permitAll()
                        .requestMatchers("/error").permitAll()
                        // Lo único que puede hacer un diseñador de la plataforma en el panel (ADR-0009 §5): ver sus
                        // gimnasios asignados y entrar a diseñar. Todo lo demás del panel es solo del superadmin.
                        .requestMatchers(HttpMethod.GET, "/api/panel/sesion/yo", "/api/panel/gimnasios").hasAnyRole("SUPERADMIN", "DISENADOR")
                        .requestMatchers(HttpMethod.POST, "/api/panel/gimnasios/*/entrar").hasAnyRole("SUPERADMIN", "DISENADOR")
                        .requestMatchers("/api/panel/**").hasRole("SUPERADMIN")
                        // Cualquier otra cosa en el dominio del panel (por ejemplo, un endpoint de gimnasio): denegado.
                        .anyRequest().denyAll())
                .csrf(csrf -> {
                    csrf.spa();
                    csrf.csrfTokenRepository(tokensCsrf);
                })
                .securityContext(contexto -> contexto.securityContextRepository(contextos))
                .exceptionHandling(errores -> errores.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .formLogin(formulario -> formulario.disable())
                .httpBasic(basic -> basic.disable())
                .logout(salir -> salir
                        .logoutUrl("/api/panel/sesion/salir")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .addFilterAfter(new FiltroSesionDelPanel(), SecurityContextHolderFilter.class)
                .addFilterAfter(new FiltroVencimientoAbsoluto(reloj, propiedades.sesion().vencimientoAbsoluto()),
                        FiltroSesionDelPanel.class);
        return http.build();
    }
}
