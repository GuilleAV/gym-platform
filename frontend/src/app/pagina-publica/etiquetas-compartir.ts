import { Injectable, inject } from '@angular/core';
import { Meta, Title } from '@angular/platform-browser';
import { PaginaPublica, urlFoto } from './pagina.modelos';

/** Lo que muestran Google, WhatsApp o Instagram cuando alguien comparte el enlace del gimnasio. */
export interface Etiquetas {
  titulo: string;
  descripcion: string;
  /** Dirección absoluta de la foto, o null si el gimnasio no tiene ninguna. */
  imagen: string | null;
  url: string;
}

const LARGO_DESCRIPCION = 160; // lo que Google muestra, más o menos, debajo del título

/**
 * Arma las etiquetas a partir de la página (función pura: fácil de probar).
 *
 * Open Graph pide direcciones absolutas (https://gym-norte.com/api/media/…): WhatsApp baja la foto desde sus
 * servidores, no sabe en qué dominio estaba el enlace. Se usa la versión de 1600 px de la primera foto de la
 * portada; si no hay, el logo.
 */
export function etiquetasDe(pagina: PaginaPublica, bienvenida: string, origen: string): Etiquetas {
  const visibles = pagina.publicada ? pagina.bloques.filter((b) => b.visible) : [];
  const portada = visibles.find((b) => b.tipo === 'PORTADA');
  const quienes = visibles.find((b) => b.tipo === 'QUIENES_SOMOS');

  const titulo =
    portada && portada.titulo !== pagina.gimnasio
      ? `${pagina.gimnasio} · ${portada.titulo}`
      : pagina.gimnasio;
  const descripcion = recortar(
    portada?.frase || quienes?.texto || bienvenida || `Página de ${pagina.gimnasio}.`,
  );
  const foto = portada?.fotos[0];
  const imagen = foto
    ? origen + urlFoto(foto, '1600')
    : pagina.tema.logo
      ? origen + urlFoto(pagina.tema.logo, '800')
      : null;
  return { titulo, descripcion, imagen, url: `${origen}/` };
}

function recortar(texto: string): string {
  const limpio = texto.replace(/\s+/g, ' ').trim();
  return limpio.length <= LARGO_DESCRIPCION
    ? limpio
    : limpio.slice(0, LARGO_DESCRIPCION - 1).trimEnd() + '…';
}

/**
 * Escribe las etiquetas en el <head>. En el servidor (SSR) quedan dentro del HTML: es lo único que leen los
 * robots de WhatsApp y Facebook, que no ejecutan JavaScript. En el navegador se repite igual, para que la
 * pestaña tenga el título correcto también al volver a "/" sin recargar.
 *
 * Meta y Title escapan los valores: un título con comillas o "<" no rompe el HTML.
 */
@Injectable({ providedIn: 'root' })
export class EtiquetasCompartir {
  private readonly titulo = inject(Title);
  private readonly meta = inject(Meta);

  aplicar(etiquetas: Etiquetas): void {
    this.titulo.setTitle(etiquetas.titulo);
    this.meta.updateTag({ name: 'description', content: etiquetas.descripcion });
    this.meta.updateTag({ property: 'og:type', content: 'website' });
    this.meta.updateTag({ property: 'og:title', content: etiquetas.titulo });
    this.meta.updateTag({ property: 'og:description', content: etiquetas.descripcion });
    this.meta.updateTag({ property: 'og:url', content: etiquetas.url });
    if (etiquetas.imagen) {
      this.meta.updateTag({ property: 'og:image', content: etiquetas.imagen });
      this.meta.updateTag({ name: 'twitter:card', content: 'summary_large_image' });
    } else {
      this.meta.removeTag("property='og:image'");
      this.meta.updateTag({ name: 'twitter:card', content: 'summary' });
    }
  }
}
