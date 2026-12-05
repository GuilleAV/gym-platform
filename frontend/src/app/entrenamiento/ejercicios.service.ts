import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export interface Musculo {
  codigo: string;
  nombre: string;
  grupo: string;
}

export interface Ejercicio {
  id: number;
  nombre: string;
  descripcion: string | null;
  equipo: string;
  medida: 'REPETICIONES' | 'TIEMPO';
  origen: 'FABRICA' | 'GIMNASIO';
  videoUrl: string | null;
  activo: boolean;
  principales: string[];
  secundarios: string[];
}

export interface DatosEjercicio {
  nombre: string;
  descripcion: string | null;
  equipo: string;
  medida: string;
  principales: string[];
  secundarios: string[];
  videoUrl: string | null;
}

export type ResultadoGuardar =
  { tipo: 'ok' } | { tipo: 'errores'; errores: string[] } | { tipo: 'conflicto'; mensaje: string };

export const GRUPOS: { codigo: string; nombre: string }[] = [
  { codigo: 'PECHO', nombre: 'Pecho' },
  { codigo: 'ESPALDA', nombre: 'Espalda' },
  { codigo: 'HOMBROS', nombre: 'Hombros' },
  { codigo: 'BRAZOS', nombre: 'Brazos' },
  { codigo: 'CORE', nombre: 'Core' },
  { codigo: 'PIERNAS', nombre: 'Piernas' },
  { codigo: 'CARDIO', nombre: 'Cardio' },
];

export const EQUIPOS: Record<string, string> = {
  BARRA: 'Barra',
  MANCUERNAS: 'Mancuernas',
  MAQUINA: 'Máquina',
  POLEA: 'Polea',
  PESO_CORPORAL: 'Peso corporal',
  KETTLEBELL: 'Pesa rusa',
  BANDA: 'Banda elástica',
  CARDIO: 'Cardio',
  OTRO: 'Otro',
};

/** El catálogo de ejercicios del gimnasio (ADR-0012). El backend exige rol de profesor o administrador. */
@Injectable({ providedIn: 'root' })
export class EjerciciosService {
  private readonly http = inject(HttpClient);

  buscar(texto: string, grupo: string, ocultos: boolean): Promise<Ejercicio[]> {
    const params: Record<string, string> = {};
    if (texto.trim()) params['q'] = texto.trim();
    if (grupo) params['grupo'] = grupo;
    if (ocultos) params['ocultos'] = 'true';
    return firstValueFrom(this.http.get<Ejercicio[]>('/api/ejercicios', { params }));
  }

  musculos(): Promise<Musculo[]> {
    return firstValueFrom(this.http.get<Musculo[]>('/api/ejercicios/musculos'));
  }

  async guardar(id: number | null, datos: DatosEjercicio): Promise<ResultadoGuardar> {
    try {
      if (id === null) {
        await firstValueFrom(this.http.post('/api/ejercicios', datos));
      } else {
        await firstValueFrom(this.http.put(`/api/ejercicios/${id}`, datos));
      }
      return { tipo: 'ok' };
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 400) {
        return { tipo: 'errores', errores: error.error?.errores ?? ['Revisá los datos'] };
      }
      if (error instanceof HttpErrorResponse && error.status === 409) {
        return { tipo: 'conflicto', mensaje: error.error?.error ?? 'No se pudo guardar' };
      }
      throw error;
    }
  }

  async cambiarVisible(id: number, visible: boolean): Promise<void> {
    await firstValueFrom(this.http.put(`/api/ejercicios/${id}/visible`, { visible }));
  }
}
