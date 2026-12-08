import { Routes } from '@angular/router';
import { PaginaInicio } from './inicio/pagina-inicio';
import { PaginaPublica } from './pagina-publica/pagina-publica';
import {
  soloAdministrador,
  soloDisenador,
  soloPersonal,
  soloProfesor,
  soloAlumno,
  soloConRolProfesor,
} from './recepcion/solo-personal.guard';

/**
 * Rutas de la app. La página pública (/) y el ingreso (/ingresar) se cargan enseguida: son lo primero que ve todo el
 * mundo. El resto se carga en diferido (loadComponent): un alumno que solo entra a ver su rutina nunca descarga el
 * código de la recepción.
 */
export const routes: Routes = [
  { path: '', component: PaginaPublica, pathMatch: 'full' },
  { path: 'ingresar', component: PaginaInicio },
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
    path: 'inscripcion',
    loadComponent: () =>
      import('./inscripcion-publica/pagina-inscripcion').then((m) => m.PaginaInscripcion),
  },
  {
    path: 'inscripcion/confirmar',
    loadComponent: () =>
      import('./inscripcion-publica/pagina-confirmar').then((m) => m.PaginaConfirmar),
  },
  {
    path: 'postulacion',
    loadComponent: () =>
      import('./inscripcion-publica/pagina-postulacion').then((m) => m.PaginaPostulacion),
  },
  {
    path: 'postulacion/confirmar',
    data: { tipo: 'postulacion' },
    loadComponent: () =>
      import('./inscripcion-publica/pagina-confirmar').then((m) => m.PaginaConfirmar),
  },
  {
    path: 'profesores',
    canActivate: [soloAdministrador],
    loadComponent: () => import('./profesores/pagina-profesores').then((m) => m.PaginaProfesores),
  },
  {
    path: 'mi-perfil',
    canActivate: [soloConRolProfesor],
    loadComponent: () => import('./profesores/pagina-mi-perfil').then((m) => m.PaginaMiPerfil),
  },
  {
    // La tablet del gimnasio: sin sesión de usuario (la autoriza su propia cookie de terminal).
    path: 'kiosco',
    loadComponent: () => import('./kiosco/pagina-kiosco').then((m) => m.PaginaKiosco),
  },
  {
    path: 'caja',
    canActivate: [soloPersonal],
    loadComponent: () => import('./cobros/pagina-caja').then((m) => m.PaginaCaja),
  },
  {
    path: 'cobros',
    canActivate: [soloAdministrador],
    loadComponent: () => import('./cobros/pagina-config-cobros').then((m) => m.PaginaConfigCobros),
  },
  {
    path: 'planes',
    canActivate: [soloAdministrador],
    loadComponent: () => import('./planes/pagina-planes').then((m) => m.PaginaPlanes),
  },
  {
    path: 'kiosco/terminales',
    canActivate: [soloAdministrador],
    loadComponent: () => import('./kiosco/pagina-terminales').then((m) => m.PaginaTerminales),
  },
  {
    path: 'mi-kiosco',
    canActivate: [soloAlumno],
    loadComponent: () => import('./kiosco/pagina-mi-kiosco').then((m) => m.PaginaMiKiosco),
  },
  {
    path: 'alumnos',
    canActivate: [soloPersonal],
    loadComponent: () => import('./alumnos/pagina-alumnos').then((m) => m.PaginaAlumnos),
  },
  {
    path: 'alumnos/:id',
    canActivate: [soloPersonal],
    loadComponent: () => import('./alumnos/pagina-alumno').then((m) => m.PaginaAlumno),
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
  {
    path: 'pagina',
    canActivate: [soloDisenador],
    loadComponent: () => import('./editor/pagina-editor').then((m) => m.PaginaEditor),
  },
  {
    path: 'ejercicios',
    canActivate: [soloProfesor],
    loadComponent: () =>
      import('./entrenamiento/pagina-ejercicios').then((m) => m.PaginaEjercicios),
  },
  {
    path: 'rutinas',
    canActivate: [soloProfesor],
    loadComponent: () => import('./entrenamiento/pagina-rutinas').then((m) => m.PaginaRutinas),
  },
  {
    path: 'rutinas/:id',
    canActivate: [soloProfesor],
    loadComponent: () => import('./entrenamiento/pagina-rutina').then((m) => m.PaginaRutina),
  },
  {
    path: 'entrenar',
    canActivate: [soloAlumno],
    loadComponent: () =>
      import('./entrenamiento/pagina-mi-entrenamiento').then((m) => m.PaginaMiEntrenamiento),
  },
  {
    path: 'entrenar/sesion/:id',
    canActivate: [soloAlumno],
    loadComponent: () => import('./entrenamiento/pagina-sesion').then((m) => m.PaginaSesion),
  },
  {
    path: 'progreso',
    canActivate: [soloAlumno],
    loadComponent: () => import('./entrenamiento/pagina-progreso').then((m) => m.PaginaProgreso),
  },
  { path: '**', redirectTo: '' },
];
