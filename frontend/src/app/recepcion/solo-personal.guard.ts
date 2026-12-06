import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { SesionService } from '../sesion/sesion.service';

/**
 * Deja entrar a /recepcion solo al personal (Administrador o Recepción). Espera a saber quién es: si
 * alguien entra directo con el enlace, primero se carga la sesión.
 *
 * Es comodidad, no seguridad: si alguien se lo saltea, el backend le responde 403 a cada pedido.
 */
export const soloPersonal: CanActivateFn = async () => {
  const sesion = inject(SesionService);
  const router = inject(Router);
  await sesion.esperarCarga();
  return sesion.esPersonal() ? true : router.parseUrl('/');
};

/** Deja entrar a /personal solo al administrador (paso 3). Igual que el anterior: comodidad, no seguridad. */
export const soloAdministrador: CanActivateFn = async () => {
  const sesion = inject(SesionService);
  const router = inject(Router);
  await sesion.esperarCarga();
  return sesion.esAdministrador() ? true : router.parseUrl('/');
};

/** Deja entrar a /fotos solo al diseñador (y al superadmin). Comodidad: la seguridad real es el 403 del backend. */
export const soloDisenador: CanActivateFn = async () => {
  const sesion = inject(SesionService);
  const router = inject(Router);
  await sesion.esperarCarga();
  return sesion.esDisenador() ? true : router.parseUrl('/');
};

/** Deja entrar a /ejercicios y /rutinas al profesor y al administrador (ADR-0012). Comodidad: la seguridad es el 403. */
export const soloProfesor: CanActivateFn = async () => {
  const sesion = inject(SesionService);
  const router = inject(Router);
  await sesion.esperarCarga();
  return sesion.armaRutinas() ? true : router.parseUrl('/');
};

/** Deja entrar a /entrenar y /progreso al alumno (ADR-0012 §4). Comodidad: la seguridad es el 403 del backend. */
export const soloAlumno: CanActivateFn = async () => {
  const sesion = inject(SesionService);
  const router = inject(Router);
  await sesion.esperarCarga();
  return sesion.entrena() ? true : router.parseUrl('/');
};

/** Deja entrar a /mi-perfil a quien tiene el rol Profesor (no al administrador: no tiene ficha de profesor). */
export const soloConRolProfesor: CanActivateFn = async () => {
  const sesion = inject(SesionService);
  const router = inject(Router);
  await sesion.esperarCarga();
  return sesion.esProfesor() ? true : router.parseUrl('/');
};
