import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, firstValueFrom } from 'rxjs';

export type TipoPlan = 'MENSUAL' | 'PAQUETE';

/** Un precio del historial. `cancelable`: todavía no rige. */
export interface PrecioPlan {
  id: number;
  precio: number;
  vigenteDesde: string; // AAAA-MM-DD, fecha local del gimnasio
  vigente: boolean;
  cancelable: boolean;
}

export interface Plan {
  id: number;
  nombre: string;
  descripcion: string | null;
  tipo: TipoPlan;
  clases: number | null;
  vigenciaDias: number | null;
  activo: boolean;
  /** El que rige hoy; null si el plan todavía no empezó a regir. */
  precioActual: number | null;
  proximoPrecio: PrecioPlan | null;
}

export interface DetallePlan {
  plan: Plan;
  /** Del más nuevo al más viejo. */
  precios: PrecioPlan[];
}

export interface NuevoPlan {
  nombre: string;
  descripcion: string | null;
  tipo: TipoPlan;
  clases: number | null;
  vigenciaDias: number | null;
  precio: number;
  vigenteDesde: string | null;
}

export type EstadoMembresia = 'PROGRAMADA' | 'VIGENTE' | 'VENCIDA' | 'TERMINADA';

/** El plan de un alumno (ADR-0018 paso 2). */
export interface Membresia {
  id: number;
  planId: number;
  planNombre: string;
  tipo: TipoPlan;
  clases: number | null;
  desde: string;
  vence: string | null;
  hasta: string | null;
  estado: EstadoMembresia;
  motivoFin: string | null;
}

export type ResultadoPlan =
  | { tipo: 'ok'; id?: number }
  | { tipo: 'errores'; errores: string[] }
  | { tipo: 'conflicto'; mensaje: string }
  | { tipo: 'no-encontrado' };

/** Planes y precios (ADR-0018). Las reglas (sin aumentos retroactivos, etc.) las aplica el backend. */
@Injectable({ providedIn: 'root' })
export class PlanesService {
  private readonly http = inject(HttpClient);

  listar(incluirInactivos: boolean): Promise<Plan[]> {
    return firstValueFrom(this.http.get<Plan[]>('/api/planes', { params: { incluirInactivos } }));
  }

  detalle(id: number): Promise<DetallePlan> {
    return firstValueFrom(this.http.get<DetallePlan>(`/api/planes/${id}`));
  }

  crear(plan: NuevoPlan): Promise<ResultadoPlan> {
    return this.cambio(this.http.post<{ id: number }>('/api/planes', plan));
  }

  editar(id: number, nombre: string, descripcion: string | null): Promise<ResultadoPlan> {
    return this.cambio(this.http.put(`/api/planes/${id}`, { nombre, descripcion }));
  }

  cambiarActivo(id: number, activo: boolean): Promise<ResultadoPlan> {
    return this.cambio(this.http.put(`/api/planes/${id}/activo`, { activo }));
  }

  programarPrecio(id: number, precio: number, vigenteDesde: string): Promise<ResultadoPlan> {
    return this.cambio(this.http.post(`/api/planes/${id}/precios`, { precio, vigenteDesde }));
  }

  cancelarPrecio(id: number, precioId: number): Promise<ResultadoPlan> {
    return this.cambio(this.http.delete(`/api/planes/${id}/precios/${precioId}`));
  }

  membresias(alumnoId: number): Promise<Membresia[]> {
    return firstValueFrom(this.http.get<Membresia[]>(`/api/alumnos/${alumnoId}/membresias`));
  }

  asignar(alumnoId: number, planId: number, desde: string | null): Promise<ResultadoPlan> {
    return this.cambio(this.http.post(`/api/alumnos/${alumnoId}/membresias`, { planId, desde }));
  }

  /** Cambia el plan mensual: el actual termina el día anterior a `desde`. */
  cambiarPlan(alumnoId: number, planId: number, desde: string | null): Promise<ResultadoPlan> {
    return this.cambio(
      this.http.post(`/api/alumnos/${alumnoId}/membresias/cambio`, { planId, desde }),
    );
  }

  /** Termina hoy una membresía (o la anula si todavía no empezó). */
  terminar(alumnoId: number, membresiaId: number, motivo: string | null): Promise<ResultadoPlan> {
    return this.cambio(
      this.http.post(`/api/alumnos/${alumnoId}/membresias/${membresiaId}/terminar`, { motivo }),
    );
  }

  /** 400 → errores por campo, 409 → conflicto, 404 → no existe. El resto (red, 500) se propaga. */
  private async cambio(pedido: Observable<unknown>): Promise<ResultadoPlan> {
    try {
      const cuerpo = (await firstValueFrom(pedido)) as { id?: number } | null;
      return { tipo: 'ok', id: cuerpo?.id };
    } catch (error) {
      if (error instanceof HttpErrorResponse) {
        if (error.status === 400) return { tipo: 'errores', errores: error.error?.errores ?? [] };
        if (error.status === 409)
          return { tipo: 'conflicto', mensaje: error.error?.errores?.[0] ?? 'No se pudo guardar' };
        if (error.status === 404) return { tipo: 'no-encontrado' };
      }
      throw error;
    }
  }
}

/**
 * Lee un monto escrito como lo escribe alguien en Argentina: "30000", "30.000", "30.000,50", "$ 30000,5".
 * Devuelve null si no es un número. El punto se toma como separador de miles solo si tiene la forma de miles
 * ("30.000"); "30.5" se lee como 30,5.
 */
export function leerMonto(texto: string): number | null {
  let limpio = texto.replace(/[$\s]/g, '');
  if (!limpio) return null;
  if (limpio.includes(',')) {
    limpio = limpio.replace(/\./g, '').replace(',', '.');
  } else if (/^\d{1,3}(\.\d{3})+$/.test(limpio)) {
    limpio = limpio.replace(/\./g, '');
  }
  if (!/^\d+(\.\d+)?$/.test(limpio)) return null;
  return Number(limpio);
}

const PESOS = new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS' });
const PESOS_REDONDOS = new Intl.NumberFormat('es-AR', {
  style: 'currency',
  currency: 'ARS',
  maximumFractionDigits: 0,
});

/** $ 30.000 si es redondo; $ 30.000,50 si tiene centavos (nunca "$ 30.000,5"). */
export function pesos(monto: number): string {
  return (Number.isInteger(monto) ? PESOS_REDONDOS : PESOS).format(monto);
}

/** 2027-03-01 → 01/03/2027, sin pasar por Date (evita correrse un día por la zona horaria). */
export function fechaCorta(iso: string): string {
  const [a, m, d] = iso.split('-');
  return `${d}/${m}/${a}`;
}

/** Hoy en la zona del navegador, como AAAA-MM-DD. El backend decide con la zona del gimnasio. */
export function hoyIso(ahora = new Date()): string {
  const dos = (n: number) => String(n).padStart(2, '0');
  return `${ahora.getFullYear()}-${dos(ahora.getMonth() + 1)}-${dos(ahora.getDate())}`;
}
