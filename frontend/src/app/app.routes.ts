import { Routes } from '@angular/router';
import { PaginaInicio } from './inicio/pagina-inicio';
import { soloAdministrador, soloDisenador, soloPersonal } from './recepcion/solo-personal.guard';

/**
 * Rutas de la app. Inicio se carga enseguida (es lo primero que ve todo el mundo); invitación y recepción
 * se cargan en diferido, igual que bienvenida (la del personal invitado) (loadComponent): un alumno que solo entra a ver su rutina nunca descarga el
 * código de la recepción.
 */
export const routes: Routes = [
  { path: '', component: PaginaInicio },
  {
    path: 'invitacion',
    loadComponent: () => import('./invitacion/pagina-invitacion').then((m) => m.PaginaInvitacion),
  },
  {
    path: 'bienvenida',
    loadComponent: () => import('./bienvenida/pagina-bienvenida').then((m) => m.PaginaBienvenida),
  },
  {
    path: 'soporte',
    loadComponent: () => import('./soporte/pagina-soporte').then((m) => m.PaginaSoporte),
  },
  {
    path: 'recepcion',
    canActivate: [soloPersonal],
    loadComponent: () => import('./recepcion/pagina-recepcion').then((m) => m.PaginaRecepcion),
  },
  {
    path: 'personal',
    canActivate: [soloAdministrador],
    loadComponent: () => import('./personal/pagina-personal').then((m) => m.PaginaPersonal),
  },
  {
    path: 'fotos',
    canActivate: [soloDisenador],
    loadComponent: () => import('./fotos/pagina-fotos').then((m) => m.PaginaFotos),
  },
  { path: '**', redirectTo: '' },
];
