package com.gimnasio.multimedia.imagen;

/** La foto no se puede usar: formato no soportado, dañada o demasiado grande. El mensaje es para el usuario. */
public class ImagenInvalida extends Exception {
    public ImagenInvalida(String mensaje) {
        super(mensaje);
    }
}
