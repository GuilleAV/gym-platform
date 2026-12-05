import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { PaginaPublica } from './pagina.modelos';

/** Trae la página publicada del gimnasio del dominio (GET /api/pagina, sin sesión). */
@Injectable({ providedIn: 'root' })
export class PaginaPublicaService {
  private readonly http = inject(HttpClient);

  cargar(): Promise<PaginaPublica> {
    return firstValueFrom(this.http.get<PaginaPublica>('/api/pagina'));
  }
}
