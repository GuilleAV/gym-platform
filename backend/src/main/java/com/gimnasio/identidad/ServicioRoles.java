package com.gimnasio.identidad;

import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * Roles del gimnasio ACTUAL (ADR-0005). Los roles son datos: crear uno no requiere programar ni desplegar.
 * Deciden a qué partes del sistema se entra (ej. la recepción). El MFA por rol se quitó (ADR-0008).
 *
 * <p><b>Quién lo usa:</b> solo el panel del <b>superadmin</b> (todavía no existe). Por eso este servicio
 * no tiene ningún endpoint HTTP hasta que exista la identidad de plataforma con su autorización.</p>
 */
@Service
public class ServicioRoles {

    /** Igual que el CHECK de la base: se valida acá para dar un error claro antes de llegar a MySQL. */
    private static final Pattern CODIGO_VALIDO = Pattern.compile("^[A-Z][A-Z0-9_]{1,39}$");

    private final BaseDelGimnasio base;

    public ServicioRoles(BaseDelGimnasio base) {
        this.base = base;
    }

    public List<Rol> listar() {
        return base.jdbc().query("SELECT codigo, nombre, activo FROM rol ORDER BY id",
                (fila, n) -> new Rol(fila.getString("codigo"), fila.getString("nombre"), fila.getBoolean("activo")));
    }

    /** Crea un rol nuevo en el gimnasio actual (ej. NUTRICIONISTA). */
    public void crear(String codigo, String nombre) {
        if (codigo == null || !CODIGO_VALIDO.matcher(codigo).matches()) {
            throw new IllegalArgumentException("Código de rol inválido: usar MAYÚSCULAS, números y _ (2 a 40 caracteres)");
        }
        if (nombre == null || nombre.isBlank() || nombre.length() > 80) {
            throw new IllegalArgumentException("El nombre del rol es obligatorio (hasta 80 caracteres)");
        }
        base.jdbc().update("INSERT INTO rol (codigo, nombre) VALUES (?, ?)", codigo, nombre.strip());
    }

    /** ¿Existe un rol con ese código en el gimnasio actual? */
    public boolean existe(String codigo) {
        Boolean existe = base.jdbc().queryForObject("SELECT EXISTS (SELECT 1 FROM rol WHERE codigo = ?)", Boolean.class, codigo);
        return Boolean.TRUE.equals(existe);
    }
}
