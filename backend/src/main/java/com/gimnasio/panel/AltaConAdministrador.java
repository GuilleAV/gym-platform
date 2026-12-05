package com.gimnasio.panel;

import java.util.Locale;

import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.InvitacionesDePersonal;
import com.gimnasio.notificaciones.Correos;
import com.gimnasio.plataforma.AltaDeGimnasios;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.Gimnasios;

/**
 * UC-01: el superadmin crea un gimnasio y le manda la invitación a su primer administrador.
 *
 * <ol>
 *   <li>Crea el gimnasio: base propia, usuario MySQL propio, migraciones y dominio ({@link AltaDeGimnasios}).</li>
 *   <li>Adentro de ese gimnasio, crea la cuenta del administrador SIN contraseña, con el rol ADMINISTRADOR, y una
 *       invitación ({@link InvitacionesDePersonal}).</li>
 *   <li>Le manda el correo con el enlace, en el dominio DEL GIMNASIO: ahí elige su contraseña.</li>
 * </ol>
 *
 * <p>El correo sale al final, después de que todo quedó guardado: si algo falla antes, no le llega una invitación a
 * algo que no existe.</p>
 */
@Service
public class AltaConAdministrador {

    /** El gimnasio creado y si se mandó la invitación. */
    public record Resultado(long gimnasioId, String slug, String enlaceBase) {
    }

    /** Ya hay un gimnasio con ese slug: "Nuevo gimnasio" no reutiliza uno existente. */
    public static class SlugExistente extends RuntimeException {
        SlugExistente() {
            super("Ya existe un gimnasio con ese identificador");
        }
    }

    private final Gimnasios gimnasios;
    private final AltaDeGimnasios alta;
    private final InvitacionesDePersonal invitaciones;
    private final Correos correos;
    private final Auditoria auditoria;

    AltaConAdministrador(Gimnasios gimnasios, AltaDeGimnasios alta, InvitacionesDePersonal invitaciones, Correos correos,
            Auditoria auditoria) {
        this.gimnasios = gimnasios;
        this.alta = alta;
        this.invitaciones = invitaciones;
        this.correos = correos;
        this.auditoria = auditoria;
    }

    /**
     * @param pedido      lo que completó el superadmin (ya validado con {@link NuevoGimnasio#errores()})
     * @param superadmin  correo del superadmin, para la auditoría del gimnasio
     * @param esquemaYPuerto cómo se arma el enlace: el mismo esquema y puerto por el que entró al panel
     *                    ({@code http://…:4200} en desarrollo, {@code https://…} en producción)
     * @throws SlugExistente            si ya hay un gimnasio con ese slug
     * @throws IllegalArgumentException si el dominio no es válido o ya es de otro gimnasio
     */
    public Resultado crear(NuevoGimnasio pedido, String superadmin, EsquemaYPuerto esquemaYPuerto) throws Exception {
        if (gimnasios.existe(pedido.slug())) {
            throw new SlugExistente();
        }
        String dominio = pedido.dominio().strip().toLowerCase(Locale.ROOT);
        GimnasioActual gimnasio = alta.darDeAlta(pedido.slug(), pedido.nombre().strip(), dominio);

        String actor = "superadmin:" + superadmin;
        String token = ContextoGimnasio.ejecutarPara(gimnasio, () -> {
            auditoria.registrar(actor, "GIMNASIO_CREADO", "gimnasio", gimnasio.id(), null);
            String nuevo = invitaciones.invitar(pedido.emailAdministrador(), pedido.nombreAdministrador().strip(),
                    "ADMINISTRADOR");
            auditoria.registrar(actor, "ADMINISTRADOR_INVITADO", "usuario", null, null);
            return nuevo;
        });

        String enlaceBase = esquemaYPuerto.urlPara(dominio);
        correos.enviar(InvitacionesDePersonal.correo(pedido.emailAdministrador().strip(), pedido.nombreAdministrador().strip(),
                gimnasio.nombre(), "Administrador del gimnasio", enlaceBase + "/bienvenida#t=" + token));
        return new Resultado(gimnasio.id(), gimnasio.slug(), enlaceBase);
    }

    /** Esquema y puerto del request del panel, para armar la URL del gimnasio nuevo. */
    public record EsquemaYPuerto(String esquema, int puerto) {

        public String urlPara(String dominio) {
            boolean estandar = ("http".equals(esquema) && puerto == 80) || ("https".equals(esquema) && puerto == 443);
            return esquema + "://" + dominio + (estandar ? "" : ":" + puerto);
        }
    }
}
