# ADR-0015: La app instalable (PWA) de cada gimnasio

- **Estado:** Aceptado (2026-12-05)
- **Decisores:** GuilleAV ("terminemos la Fase 1"), con propuesta técnica de Claude, tomada por defecto
- **Requisitos:** RUT-05 (celular), revisión de la especificación (PWA en vez de apps de tienda)

## Contexto

El alumno usa el sistema desde el celular, en el gimnasio. Publicar una app por gimnasio en Google Play y App Store
cuesta plata, semanas de revisión y una cuenta de desarrollador por tienda. Una PWA se instala desde el navegador y se
abre a pantalla completa, con su ícono, como cualquier app.

## Decisión

### 1. Un manifiesto por gimnasio, servido por el backend

- `GET /api/app/manifest.webmanifest` arma el manifiesto con los datos del gimnasio **del dominio**: nombre, nombre
  corto (12 caracteres, lo que entra debajo del ícono), color principal (`theme_color`) e íconos.
- `GET /api/app/icono-{180|192|512}.png`: dibujados con Java2D, sin fuentes (no dependen del servidor):
  - con logo → el logo sobre un círculo blanco, en el color principal;
  - sin logo → una mancuerna blanca.
  - Todo dentro del 60 % central: la "zona segura" de los íconos *maskable* (Android los recorta en círculo, gota o
    cuadrado).
- Quedan en memoria (LRU de 300). La clave incluye logo y color: si el superadmin los cambia, se dibujan de nuevo.
  El manifiesto los pide con `?v=` para que el navegador no use el viejo.
- Un solo build de Angular para todos los gimnasios: nada se compila por gimnasio.

### 2. Service worker de Angular (`@angular/service-worker`)

- Guarda el esqueleto de la app (JS, CSS, `index.csr.html`): abre rápido aunque la señal sea mala.
- **No guarda nada de `/api`**: son datos personales, cambian todo el tiempo y en un celular compartido no deben
  quedar guardados.
- Navegación `freshness`: se pide primero al servidor (así "/" sigue llegando armada con SSR); sin conexión, se usa el
  esqueleto guardado.
- Cada dominio es un "origen" distinto para el navegador: el service worker y su caché de un gimnasio nunca ven los de
  otro.
- `ngsw-worker.js` y `ngsw.json` se sirven **sin caché** (el resto del build, un año): si no, el celular nunca se
  enteraría de una versión nueva.
- "Hay una versión nueva → Actualizar": aviso abajo de todo cuando el service worker terminó de bajar la versión nueva.

### 3. Instalar

- Android y Chrome: botón "Instalar la app en este celular" (evento `beforeinstallprompt`), en el inicio del alumno.
- iPhone y iPad: Safari no tiene ese evento; se explica "Compartir → Agregar a inicio".

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| Apps nativas en las tiendas | Costo, revisión por tienda y por gimnasio, dos bases de código. |
| `ng add @angular/pwa` tal cual | Genera un manifiesto e íconos fijos: serían iguales para todos los gimnasios. |
| Guardar respuestas de la API para usar sin conexión | Datos personales en el celular y riesgo de mostrar datos viejos. El kiosco (F1-8) resuelve la sincronización aparte. |

## Cuándo revisar (umbral)

- Hacen falta notificaciones push (recordatorios, vencimientos) → Web Push con claves VAPID por plataforma.
- Un gimnasio exige estar en las tiendas → empaquetar la misma PWA (TWA en Android).
