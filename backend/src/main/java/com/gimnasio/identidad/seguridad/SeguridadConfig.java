package com.gimnasio.identidad.seguridad;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.savedrequest.NullRequestCache;

import java.time.Clock;
import java.util.List;

import com.gimnasio.identidad.Contrasenias;

/**
 * Configuración de Spring Security (paso 0.6).
 *
 * <ul>
 *   <li><b>Denegar por defecto:</b> todo requiere sesión salvo una lista corta de endpoints públicos.</li>
 *   <li><b>Sesión en cookie HttpOnly</b> (Spring Session, en la base del gimnasio): el JavaScript de la
 *       página no puede leerla, así que un XSS no puede robarla.</li>
 *   <li><b>CSRF:</b> como el navegador manda la cookie solo, otra página podría disparar un POST "en
 *       nombre" del usuario. El token CSRF (cookie legible + header X-XSRF-TOKEN) lo impide: una página
 *       ajena no puede leer la cookie para copiar el valor en el header.</li>
 *   <li><b>Sin formulario de login ni Basic:</b> la API es JSON y responde 401, nunca una redirección.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableConfigurationProperties(PropiedadesSeguridad.class)
class SeguridadConfig {

    /** Cookie del token CSRF con prefijo __Host-: no puede ser pisada desde otro subdominio (otro gimnasio). */
    static final String COOKIE_CSRF = "__Host-XSRF-TOKEN";

    /** {@code @Order(2)}: después de la cadena del panel ({@link SeguridadPanelConfig}), que solo atiende su dominio. */
    @Bean
    @Order(2)
    SecurityFilterChain cadenaDeSeguridad(HttpSecurity http, CookieCsrfTokenRepository tokensCsrf,
            SecurityContextRepository contextos, Clock reloj, PropiedadesSeguridad propiedades) throws Exception {
        http
                .authorizeHttpRequests(permisos -> permisos
                        .requestMatchers(HttpMethod.GET, "/api/gimnasio", "/api/gimnasio/bienvenida", "/api/sesion/csrf",
                                "/api/sesion/actual").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/sesion/ingresar").permitAll()
                        // "Olvidé mi contraseña" (ADR-0008 §3).
                        .requestMatchers(HttpMethod.POST, "/api/sesion/clave/olvide", "/api/sesion/clave/restablecer")
                                .permitAll()
                        // Quien fue invitado al personal elige su contraseña (paso 2B): públicos, pero exigen el token.
                        .requestMatchers(HttpMethod.POST, "/api/bienvenida/abrir", "/api/bienvenida/aceptar").permitAll()
                        // "Entrar a Gym X": el superadmin canjea su pase de 60 segundos (ADR-0003 §2).
                        .requestMatchers(HttpMethod.POST, "/api/soporte/canjear").permitAll()
                        // Completar la ficha con la invitación: públicos, pero exigen la "sesión de ficha" (ADR-0007).
                        .requestMatchers(HttpMethod.POST, "/api/invitacion/abrir", "/api/ficha/enviar").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/ficha").permitAll()
                        .requestMatchers(HttpMethod.PUT, "/api/ficha").permitAll()
                        // Inscripción en el mostrador (ADR-0007 §3): solo personal autorizado.
                        // Inscripción pública desde la página del gimnasio (ADR-0010): el desafío antirrobots, el
                        // formulario y la confirmación del correo. La bandeja va bajo /api/inscripciones/** (recepción).
                        .requestMatchers(HttpMethod.GET, "/api/inscripcion/desafio").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/inscripcion/solicitud", "/api/inscripcion/confirmar").permitAll()
                        .requestMatchers("/api/inscripciones", "/api/inscripciones/**").hasAnyRole("ADMINISTRADOR", "RECEPCION")
                        // Cobros (ADR-0018): anular un cobro y bonificar, solo el administrador. Va ANTES de la regla
                        // general de /api/alumnos/** porque Spring aplica la primera que coincide.
                        .requestMatchers(HttpMethod.POST, "/api/alumnos/*/pagos/*/anular", "/api/alumnos/*/bonificaciones",
                                "/api/alumnos/*/bonificaciones/*/anular").hasRole("ADMINISTRADOR")
                        .requestMatchers("/api/alumnos", "/api/alumnos/**").hasAnyRole("ADMINISTRADOR", "RECEPCION")
                        // Caja por turno: cada uno la suya. El historial de todos los turnos, solo el administrador.
                        .requestMatchers(HttpMethod.GET, "/api/caja/turnos").hasRole("ADMINISTRADOR")
                        .requestMatchers("/api/caja/**").hasAnyRole("ADMINISTRADOR", "RECEPCION")
                        // Medios de pago: la recepción los ve para cobrar; configurarlos (y todo /api/cobros), el admin.
                        .requestMatchers(HttpMethod.GET, "/api/cobros/medios").hasAnyRole("ADMINISTRADOR", "RECEPCION")
                        .requestMatchers("/api/cobros/**").hasRole("ADMINISTRADOR")
                        // Postulación de profesores (ADR-0013): el formulario y la confirmación, públicos. La bandeja y
                        // las fichas, solo el administrador (contratar es decisión de la dirección, no de la recepción).
                        .requestMatchers(HttpMethod.POST, "/api/postulacion", "/api/postulacion/confirmar").permitAll()
                        .requestMatchers("/api/profesores", "/api/profesores/**").hasRole("ADMINISTRADOR")
                        .requestMatchers("/api/mi-perfil-profesor").hasRole("PROFESOR")
                        // Kiosco (ADR-0016): las terminales las maneja el administrador; el PIN propio, el alumno. El
                        // resto de /api/kiosco no usa sesión: lo autoriza la cookie de la TABLET enrolada (y el PIN), y
                        // eso lo verifica KioscoController en cada pedido.
                        .requestMatchers("/api/kiosco/terminales", "/api/kiosco/terminales/**").hasRole("ADMINISTRADOR")
                        .requestMatchers("/api/mi-kiosco").hasRole("ALUMNO")
                        .requestMatchers("/api/kiosco/**").permitAll()
                        // Planes y precios (ADR-0018): verlos, el administrador y la recepción (los ofrece al
                        // inscribir); crear, editar, desactivar y cambiar precios, solo el administrador.
                        .requestMatchers(HttpMethod.GET, "/api/planes", "/api/planes/**").hasAnyRole("ADMINISTRADOR", "RECEPCION")
                        .requestMatchers("/api/planes", "/api/planes/**").hasRole("ADMINISTRADOR")
                        // El personal del gimnasio (paso 3): solo el administrador invita y ve al personal.
                        .requestMatchers("/api/personal", "/api/personal/**").hasRole("ADMINISTRADOR")
                        // Entrenamiento (ADR-0012): el catálogo de ejercicios es del profesor y del administrador.
                        .requestMatchers("/api/ejercicios", "/api/ejercicios/**").hasAnyRole("PROFESOR", "ADMINISTRADOR")
                        .requestMatchers("/api/rutinas", "/api/rutinas/**").hasAnyRole("PROFESOR", "ADMINISTRADOR")
                        .requestMatchers("/api/mi-entrenamiento", "/api/mi-entrenamiento/**").hasRole("ALUMNO")
                        // Fotos del gimnasio (ADR-0004): verlas, público (el controlador oculta las privadas); subir,
                        // listar y borrar, el diseñador y el superadmin. El administrador del gimnasio no toca la página.
                        .requestMatchers(HttpMethod.GET, "/api/media/*/*").permitAll()
                        .requestMatchers("/api/media", "/api/media/**").hasAnyRole("DISENADOR", "SUPERADMIN")
                        // La página pública (ADR-0009): verla, cualquiera; colores y logo, solo el superadmin; el resto
                        // (borrador, publicar, historial), el diseñador y el superadmin. El administrador no.
                        .requestMatchers(HttpMethod.GET, "/api/pagina").permitAll()
                        // La app instalable (ADR-0015): el navegador pide el manifiesto y los íconos sin sesión.
                        .requestMatchers(HttpMethod.GET, "/api/app/manifest.webmanifest", "/api/app/icono-*.png").permitAll()
                        .requestMatchers("/api/pagina/tema").hasRole("SUPERADMIN")
                        .requestMatchers("/api/pagina/**").hasAnyRole("DISENADOR", "SUPERADMIN")
                        // Los endpoints del panel solo existen en el dominio del panel (ADR-0003).
                        .requestMatchers("/api/panel/**").denyAll()
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                .csrf(csrf -> {
                    csrf.spa();
                    csrf.csrfTokenRepository(tokensCsrf);
                })
                .securityContext(contexto -> contexto.securityContextRepository(contextos))
                // Sin sesión → 401 (no una redirección a una página de login que no existe).
                .exceptionHandling(errores -> errores.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                // No guardar "la página que quería ver" en la sesión: crearía sesiones para anónimos.
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .formLogin(formulario -> formulario.disable())
                .httpBasic(basic -> basic.disable())
                .logout(salir -> salir
                        .logoutUrl("/api/sesion/salir")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .addFilterAfter(new FiltroGimnasioDeLaSesion(), SecurityContextHolderFilter.class)
                // Después de verificar el gimnasio: vida máxima de la sesión desde el ingreso.
                .addFilterAfter(new FiltroVencimientoAbsoluto(reloj, propiedades.sesion().vencimientoAbsoluto()),
                        FiltroGimnasioDeLaSesion.class);
        return http.build();
    }

    /**
     * El reloj de la seguridad (bloqueos, vencimientos). Inyectarlo en vez de llamar a
     * {@code System.currentTimeMillis()} permite que los tests usen un reloj fijo o adelantado.
     */
    @Bean
    Clock reloj() {
        return Clock.systemUTC();
    }

    @Bean
    PasswordEncoder codificadorDeContrasenias() {
        return Contrasenias.codificador();
    }

    @Bean
    AuthenticationManager gestorDeAutenticacion(UserDetailsService usuarios, PasswordEncoder codificador) {
        DaoAuthenticationProvider proveedor = new DaoAuthenticationProvider(usuarios);
        // DaoAuthenticationProvider también calcula un hash "de mentira" cuando el usuario no existe,
        // para que el tiempo de respuesta no delate qué correos están registrados.
        proveedor.setPasswordEncoder(codificador);
        return new ProviderManager(proveedor);
    }

    @Bean
    CookieCsrfTokenRepository tokensCsrf() {
        CookieCsrfTokenRepository repositorio = CookieCsrfTokenRepository.withHttpOnlyFalse(); // Angular necesita leerla
        repositorio.setCookieName(COOKIE_CSRF);
        repositorio.setCookiePath("/");
        repositorio.setCookieCustomizer(cookie -> cookie.secure(true).sameSite("Strict"));
        return repositorio;
    }

    @Bean
    SecurityContextRepository repositorioDeContextos() {
        return new HttpSessionSecurityContextRepository();
    }

    /** Al iniciar sesión: nuevo ID de sesión (contra session fixation) y nuevo token CSRF. */
    @Bean
    SessionAuthenticationStrategy estrategiaAlIngresar(CookieCsrfTokenRepository tokensCsrf) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(),
                new CsrfAuthenticationStrategy(tokensCsrf)));
    }
}
