import { DOCUMENT, isPlatformServer } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { Injectable, PLATFORM_ID, REQUEST_CONTEXT, TransferState, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { PAGINA_INICIAL, leerPrecarga } from '../ssr/precarga';
import { PaginaPublica } from './pagina.modelos';

/** Trae la página publicada del gimnasio del dominio (GET /api/pagina, sin sesión). */
@Injectable({ providedIn: 'root' })
export class PaginaPublicaService {
  private readonly http = inject(HttpClient);
  private readonly transferencia = inject(TransferState);
  private readonly documento = inject(DOCUMENT);
  private readonly precarga = leerPrecarga(inject(REQUEST_CONTEXT, { optional: true }));
  /** En el servidor no se pide nada: la página la trajo server.ts (ver ssr/precarga.ts). */
  readonly enElServidor = isPlatformServer(inject(PLATFORM_ID));

  cargar(): Promise<PaginaPublica> {
    return firstValueFrom(this.http.get<PaginaPublica>('/api/pagina'));
  }

  /**
   * La página que ya vino armada desde el servidor, o null. En el navegador se usa una sola vez: si después se
   * vuelve a "/" sin recargar, se pide de nuevo (puede haber cambiado).
   */
  precargada(): PaginaPublica | null {
    if (this.enElServidor) {
      const pagina = this.precarga?.pagina ?? null;
      if (pagina) {
        this.transferencia.set(PAGINA_INICIAL, pagina);
      }
      return pagina;
    }
    const pagina = this.transferencia.get(PAGINA_INICIAL, null);
    this.transferencia.remove(PAGINA_INICIAL);
    return pagina;
  }

  /** https://gym-norte.com: en el servidor lo dice server.ts; en el navegador, la barra de direcciones. */
  origen(): string {
    return this.precarga?.origen ?? this.documento.location?.origin ?? '';
  }
}
