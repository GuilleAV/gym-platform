package com.gimnasio.identidad;

import java.util.List;
import java.util.Optional;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.gimnasio.plataforma.BaseDelPanel;

/**
 * Las cuentas del panel de la plataforma (ADR-0003): hoy, solo el superadmin.
 *
 * <p>Viven en el catálogo ({@code gym_platform.usuario_plataforma}), no en la base de ningún gimnasio: hay
 * <b>una</b> cuenta de superadmin para todos los gimnasios, no N copias. Todo método corre en el contexto del panel
 * ({@link com.gimnasio.plataforma.ContextoPanel}): {@link BaseDelPanel} falla fuera de él.</p>
 */
@Service
public class ServicioSuperadmins {

    /** El rol que Spring Security compara en {@code hasRole("SUPERADMIN")}. */
    public static final String ROL = "SUPERADMIN";

    private final BaseDelPanel base;
    private final PasswordEncoder codificador;

    ServicioSuperadmins(BaseDelPanel base, PasswordEncoder codificador) {
        this.base = base;
        this.codificador = codificador;
    }

    /**
     * Crea el superadmin si no existe (idempotente: si ya existe, no toca su contraseña). Lo usan el perfil demo y,
     * más adelante, el comando de instalación.
     *
     * @throws IllegalArgumentException si la contraseña no tiene un largo válido
     */
    public void crearSiNoExiste(String email, String nombre, String clave) {
        if (!Contrasenias.largoValido(clave)) {
            throw new IllegalArgumentException(ServicioUsuarios.mensajeDeLargo());
        }
        base.jdbc().update("INSERT IGNORE INTO usuario_plataforma (email, nombre, hash_clave) VALUES (?, ?, ?)",
                ServicioUsuarios.normalizarEmail(email), nombre, codificador.encode(clave));
    }

    public Optional<String> nombreDe(String email) {
        return base.jdbc().queryForList("SELECT nombre FROM usuario_plataforma WHERE email = ?", String.class,
                ServicioUsuarios.normalizarEmail(email)).stream().findFirst();
    }

    /** Para Spring Security: la cuenta con su hash y su rol. El mensaje de la excepción nunca llega al cliente. */
    public UserDetails cargar(String email) {
        List<UserDetails> encontrados = base.jdbc().query(
                "SELECT email, hash_clave, rol, estado FROM usuario_plataforma WHERE email = ?",
                (fila, n) -> User.withUsername(fila.getString("email"))
                        .password(fila.getString("hash_clave") == null ? "" : fila.getString("hash_clave")) // invitado: nunca coincide
                        .disabled(!"ACTIVO".equals(fila.getString("estado")))
                        .authorities(List.of(new SimpleGrantedAuthority("ROLE_" + fila.getString("rol"))))
                        .build(),
                ServicioUsuarios.normalizarEmail(email));
        if (encontrados.isEmpty()) {
            throw new UsernameNotFoundException("cuenta de plataforma inexistente");
        }
        return encontrados.getFirst();
    }
}
