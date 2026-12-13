package com.gimnasio.notificaciones.smtp;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

/**
 * Unitario (sin Docker): cómo se arma el "De:" con el nombre del gimnasio (BUG-014). Lo importante es la seguridad:
 * el nombre lo escribe una persona y no puede colar encabezados nuevos en el correo.
 */
class CorreosSmtpTest {

    private static final String DIRECCION = "no-responder@gimnasio.test";

    @Test
    void sinNombreQuedaSoloLaDireccion() {
        assertThat(CorreosSmtp.remitente(DIRECCION, null)).isEqualTo(DIRECCION);
        assertThat(CorreosSmtp.remitente(DIRECCION, "   ")).isEqualTo(DIRECCION);
    }

    @Test
    void conNombreSeVeElGimnasioYLaDireccionNoCambia() throws AddressException {
        InternetAddress de = unaSola(CorreosSmtp.remitente(DIRECCION, "DARE Training"));

        assertThat(de.getPersonal()).isEqualTo("DARE Training");
        assertThat(de.getAddress()).isEqualTo(DIRECCION);
    }

    @Test
    void losAcentosYLasComillasSeCodificanYVuelvenIguales() throws AddressException {
        String de = CorreosSmtp.remitente(DIRECCION, "Gym \"Ñandú\" <Centro>");

        assertThat(de).as("el encabezado viaja en ASCII").matches("\\p{ASCII}+");
        assertThat(unaSola(de).getPersonal()).isEqualTo("Gym \"Ñandú\" <Centro>");
        assertThat(unaSola(de).getAddress()).isEqualTo(DIRECCION);
    }

    @Test
    void unSaltoDeLineaEnElNombreNoPuedeAgregarEncabezados() throws AddressException {
        String de = CorreosSmtp.remitente(DIRECCION, "Gym\r\nBcc: victima@otro.test");

        assertThat(de).doesNotContain("\r").doesNotContain("\n");
        InternetAddress unica = unaSola(de);
        assertThat(unica.getAddress()).isEqualTo(DIRECCION);
        assertThat(unica.getPersonal()).isEqualTo("Gym Bcc: victima@otro.test"); // queda como texto, inofensivo
    }

    @Test
    void unNombreLarguisimoSeCorta() throws AddressException {
        String de = CorreosSmtp.remitente(DIRECCION, "x".repeat(500));

        assertThat(unaSola(de).getPersonal()).hasSize(CorreosSmtp.LARGO_MAXIMO_NOMBRE);
    }

    private static InternetAddress unaSola(String encabezado) throws AddressException {
        InternetAddress[] direcciones = InternetAddress.parse(encabezado, true);
        assertThat(direcciones).as("una sola dirección en el De:").hasSize(1);
        return direcciones[0];
    }
}
