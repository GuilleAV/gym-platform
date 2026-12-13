package com.gimnasio.plataforma.sesiones;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.support.SQLErrorCodesFactory;

import com.gimnasio.plataforma.conexiones.PoolsPorGimnasio;

/**
 * Unitario: la fuente de datos de las sesiones ya "sabe" que es MySQL, así Spring no le pide una conexión sin
 * gimnasio para averiguarlo (BUG-010: WARN "Error while extracting database name" en cada arranque).
 */
class SesionesConfigTest {

    @Test
    void laFuenteDeSesionesSeRegistraComoMysqlSinPedirConexion() {
        PoolsPorGimnasio pools = mock(PoolsPorGimnasio.class);
        DataSource catalogo = mock(DataSource.class);

        DataSource fuente = new SesionesConfig().fuenteDeSesiones(pools, catalogo);

        // Sin registro, esto pediría una conexión, fallaría (no hay gimnasio) y devolvería códigos vacíos.
        assertThat(SQLErrorCodesFactory.getInstance().getErrorCodes(fuente).getDatabaseProductNames())
                .contains("MySQL");
        verifyNoInteractions(pools, catalogo);
    }

    @Test
    void sinGimnasioEnElContextoLaFuenteSigueNegandoConexiones() {
        DataSource fuente = new SesionesConfig().fuenteDeSesiones(mock(PoolsPorGimnasio.class), mock(DataSource.class));

        // La corrección no abre ninguna puerta: sin gimnasio, sigue sin haber conexión (ante la duda, denegar).
        assertThatThrownBy(fuente::getConnection).isInstanceOf(IllegalStateException.class);
    }
}
