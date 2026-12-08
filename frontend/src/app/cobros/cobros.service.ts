import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, firstValueFrom } from 'rxjs';

export interface CuotaVista {
  id: number;
  periodo: string;
  concepto: string;
  tipo: 'MENSUAL' | 'PAQUETE';
  montoBase: number;
  vence: string;
  saldo: number;
  recargoHoy: number;
  aPagarHoy: number;
  estado: 'PAGADA' | 'PENDIENTE' | 'VENCIDA';
}

export interface Movimiento {
  id: number;
  fecha: string;
  tipo: string;
  descripcion: string;
  debe: number | null;
  haber: number | null;
  saldo: number;
  pagoId: number | null;
}

export interface CobroHecho {
  id: number;
  fecha: string;
  medio: string;
  monto: number;
  referencia: string | null;
  anulado: boolean;
  registradoPor: string;
}

export interface Cuenta {
  /** + debe, − tiene a favor */
  saldo: number;
  aPagarHoy: number;
  saldoAFavor: number;
  cuotas: CuotaVista[];
  movimientos: Movimiento[];
  cobros: CobroHecho[];
}

export interface Medio {
  id: number;
  codigo: string;
  nombre: string;
  esEfectivo: boolean;
  pideReferencia: boolean;
  pideCupon: boolean;
  pideCuotas: boolean;
  recargoPorcentaje: number;
  activo: boolean;
}

export interface PedidoCobro {
  medio: string;
  monto: number;
  referencia: string | null;
  cupon: string | null;
  lote: string | null;
  cuotasTarjeta: number | null;
  claveIdempotencia: string;
}

export interface Recibo {
  pagoId: number;
  fecha: string;
  alumno: string;
  medio: string;
  comprobante: string | null;
  montoAplicado: number;
  recargoMedio: number;
  total: number;
  lineas: { descripcion: string; importe: number }[];
  saldoDespues: number;
  anulado: boolean;
  registradoPor: string;
}

export interface Bonificacion {
  id: number;
  periodo: string;
  tipo: 'PORCENTAJE' | 'MONTO';
  valor: number;
  motivo: string;
  creadaPor: string;
  aplicada: boolean;
  anulada: boolean;
}

export interface CobroDelTurno {
  pagoId: number;
  alumnoId: number;
  alumno: string;
  monto: number;
  cobradoMs: number;
  anulado: boolean;
}

export interface Turno {
  id: number;
  actor: string;
  abiertaMs: number;
  montoInicial: number;
  efectivoCobrado: number;
  esperado: number;
  cerradaMs: number | null;
  contado: number | null;
  diferencia: number | null;
  cobros: CobroDelTurno[];
}

export interface Tramo {
  dia: number;
  tipo: 'PORCENTAJE' | 'MONTO';
  valor: number;
}

export interface ParametrosCobro {
  diaGeneracion: number;
  diaVencimiento: number;
  recargoTramos: Tramo[];
  /** 0 = el gimnasio no usa la regla de ingreso tardío */
  diaCorteIngresoTardio: number;
  bloquearPorDeuda: boolean;
  diasTolerancia: number;
}

export type Resultado<T = void> = { tipo: 'ok'; valor: T } | { tipo: 'errores'; errores: string[] };

/** Cuenta corriente, cobros, caja y configuración de cobros (ADR-0018). */
@Injectable({ providedIn: 'root' })
export class CobrosService {
  private readonly http = inject(HttpClient);

  cuenta(alumnoId: number): Promise<Cuenta> {
    return firstValueFrom(this.http.get<Cuenta>(`/api/alumnos/${alumnoId}/cuenta`));
  }

  medios(): Promise<Medio[]> {
    return firstValueFrom(this.http.get<Medio[]>('/api/cobros/medios'));
  }

  cobrar(alumnoId: number, pedido: PedidoCobro): Promise<Resultado<Recibo>> {
    return this.pedir(this.http.post<Recibo>(`/api/alumnos/${alumnoId}/cobros`, pedido));
  }

  anular(alumnoId: number, pagoId: number, motivo: string): Promise<Resultado> {
    return this.pedir(
      this.http.post<void>(`/api/alumnos/${alumnoId}/pagos/${pagoId}/anular`, { motivo }),
    );
  }

  recibo(alumnoId: number, pagoId: number): Promise<Recibo> {
    return firstValueFrom(this.http.get<Recibo>(`/api/alumnos/${alumnoId}/pagos/${pagoId}`));
  }

  bonificaciones(alumnoId: number): Promise<Bonificacion[]> {
    return firstValueFrom(this.http.get<Bonificacion[]>(`/api/alumnos/${alumnoId}/bonificaciones`));
  }

  bonificar(
    alumnoId: number,
    datos: { periodo: string; tipo: string; valor: number; motivo: string },
  ): Promise<Resultado> {
    return this.pedir(this.http.post<void>(`/api/alumnos/${alumnoId}/bonificaciones`, datos));
  }

  anularBonificacion(alumnoId: number, id: number): Promise<Resultado> {
    return this.pedir(
      this.http.post<void>(`/api/alumnos/${alumnoId}/bonificaciones/${id}/anular`, {}),
    );
  }

  /** La recepción marca la entrada de quien llega sin la tablet. Avisa si debe una cuota vencida. */
  registrarEntrada(alumnoId: number): Promise<Resultado<{ debeVencida: boolean }>> {
    return this.pedir(
      this.http.post<{ debeVencida: boolean }>(`/api/alumnos/${alumnoId}/asistencia`, {}),
    );
  }

  async miTurno(): Promise<Turno | null> {
    return (await firstValueFrom(this.http.get<Turno | null>('/api/caja/turno'))) ?? null;
  }

  abrirCaja(monto: number): Promise<Resultado<Turno>> {
    return this.pedir(this.http.post<Turno>('/api/caja/turno/abrir', { monto }));
  }

  cerrarCaja(monto: number): Promise<Resultado> {
    return this.pedir(this.http.post<void>('/api/caja/turno/cerrar', { monto }));
  }

  turnos(): Promise<Turno[]> {
    return firstValueFrom(this.http.get<Turno[]>('/api/caja/turnos'));
  }

  configuracion(): Promise<ParametrosCobro> {
    return firstValueFrom(this.http.get<ParametrosCobro>('/api/cobros/configuracion'));
  }

  guardarConfiguracion(p: ParametrosCobro): Promise<Resultado> {
    return this.pedir(this.http.put<void>('/api/cobros/configuracion', p));
  }

  configurarMedio(id: number, activo: boolean, recargoPorcentaje: number): Promise<Resultado> {
    return this.pedir(
      this.http.put<void>(`/api/cobros/medios/${id}`, { activo, recargoPorcentaje }),
    );
  }

  generarCuotas(): Promise<{ creadas: number }> {
    return firstValueFrom(this.http.post<{ creadas: number }>('/api/cobros/generar-cuotas', {}));
  }

  /** 400 y 409 traen la lista de errores; 404 se traduce. El resto (red, 500) se propaga. */
  private async pedir<T>(pedido: Observable<T>): Promise<Resultado<T>> {
    try {
      return { tipo: 'ok', valor: await firstValueFrom(pedido) };
    } catch (error) {
      if (error instanceof HttpErrorResponse && (error.status === 400 || error.status === 409)) {
        return { tipo: 'errores', errores: error.error?.errores ?? ['No se pudo guardar.'] };
      }
      if (error instanceof HttpErrorResponse && error.status === 404) {
        return { tipo: 'errores', errores: ['Ya no existe. Recargá la página.'] };
      }
      throw error;
    }
  }
}

/** "referencia: poné el número de operación" → "Poné el número de operación". */
export function sinCampo(error: string): string {
  const texto = error.replace(/^[a-zA-Z]+:\s*/, '');
  return texto.charAt(0).toUpperCase() + texto.slice(1);
}

/** Una clave nueva por cobro: si el pedido se repite (doble clic, wifi lento), el servidor registra uno solo. */
export function nuevaClave(): string {
  return crypto.randomUUID();
}
