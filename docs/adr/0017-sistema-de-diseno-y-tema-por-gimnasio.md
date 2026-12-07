# ADR-0017: Sistema de diseño, tema por gimnasio (con modo oscuro) y mapa muscular

- **Estado:** Aceptado
- **Fecha:** 2026-12-07
- **Decisores:** dueño del proyecto (GuilleAV), con Claude

## Contexto

Al terminar la Fase 1, cada pantalla tenía su propio estilo: el inicio era una lista de enlaces y los formularios
no se parecían a la página del gimnasio. El dueño pidió que todo se vea profesional y con una navegación linda:
el mismo encabezado y pie de la página en los formularios, el color de la página en el fondo y un mapa del cuerpo
que marque los músculos de cada ejercicio. Todo multi-gimnasio: la demo es con **DARE Training** (negro con verde
lima), muy distinto de Gym Norte (azul sobre blanco) y Power Fit (rojo).

## Decisión

1. **Una sola hoja de estilos con tokens.** `styles.scss` nunca escribe un color de gimnasio: usa variables
   (`--color-principal`, `--fondo`, `--texto`…). `tema/colores.ts` las calcula a partir del tema y `App` las pone en
   la raíz. Agregar un gimnasio no toca CSS.
2. **El contraste lo calcula el sistema, no el gimnasio** (fórmula de WCAG 2): texto negro o blanco sobre el color
   principal; los enlaces y títulos usan el color principal solo si se lee (4,5:1 y 3:1), si no, el color del texto.
   En el editor, el superadmin ve un aviso (no un bloqueo) si el color casi no se distingue del fondo.
3. **Modo del tema: preset cerrado `CLARO | OSCURO`** (columna `pagina_tema.modo`, V18; CLARO por defecto, así los
   gimnasios existentes no cambian). No hay CSS libre por gimnasio.
4. **Tres marcos según la pantalla** (`App.marcoPara`):
   - página pública y kiosco: el suyo propio;
   - público (ingreso, inscripción, postulación, invitación): **el mismo encabezado y pie de la página**, con una
     franja del color del gimnasio detrás del formulario;
   - interno: menú lateral en la compu, menú desplegable en el celular y **pestañas abajo para quien solo entrena**.
   El menú y las tarjetas del inicio salen de la misma función pura (`menuPara(roles)`).
5. **Inicio por rol:** saludo con fecha en la zona del gimnasio; el alumno ve su entrenamiento y el mapa de lo que
   trabaja; la recepción, un botón directo al mostrador.
6. **Tema sin "parpadeo":** en la página pública el tema viaja en el HTML del SSR (TransferState); en el resto se usa
   el último visto en ese dominio (localStorage, que es por dominio: un gimnasio nunca ve el de otro) mientras llega
   el real de `GET /api/pagina`.
7. **Mapa muscular propio en SVG** (`ui/mapa-muscular.ts`): frente y espalda, una zona por cada uno de los 20
   músculos de la base; principal fuerte y secundario suave con el color del gimnasio; descripción en texto para
   lectores de pantalla. Está en el catálogo (cada ejercicio, el formulario en vivo y un filtro tocando el músculo),
   en la rutina del alumno (por día) y en su inicio. Para eso cada ejercicio del día trae sus músculos (una consulta
   más por versión, nunca una por ejercicio).
8. **Tipografía:** Barlow Condensed (licencia OFL) para títulos, servida desde nuestro dominio con `@fontsource`
   (nunca desde el CDN de Google, que recibe la IP de cada visitante). Texto con la fuente del sistema (cero descarga).
9. **Íconos propios** en SVG en línea (20 trazos): sin librería, toman el color del texto.

10. **Carrusel de la portada que pasa solo** (agregado el 07/12/2026), configurable por gimnasio con opciones
    cerradas dentro del bloque Portada (JSON, sin migración): `movimiento` AUTOMATICO|MANUAL, `efecto`
    FUNDIDO|DESLIZAR (fundido con zoom lento por defecto) y `velocidad` LENTA 9 s|NORMAL 6 s|RAPIDA 4 s. Reglas fijas:
    se pausa con el mouse, el foco o el botón de pausa (WCAG 2.2.2), no se mueve con "reducir movimiento", se frena
    con la pestaña oculta, el SSR manda solo la primera foto y las demás se bajan de a una. Sin librería (Swiper
    sumaría ~40 KB).

## Alternativas consideradas

| Alternativa | Por qué se descartó |
|---|---|
| Una hoja de estilos por gimnasio | 50 gimnasios = 50 hojas que mantener; cualquier cambio de diseño se multiplica. |
| CSS libre que escribe cada gimnasio | Puede romper su propia página, meter código y hace imposible probar todos los casos. |
| Angular Material u otra librería de componentes | Mucho peso para lo que usamos y un aspecto "de plantilla"; el tema por gimnasio se complica. |
| Imagen (PNG) del cuerpo con músculos pintados | Una imagen por combinación de músculos y color; no se adapta al tema; derechos de autor de terceros. |
| Endpoint nuevo solo para el tema | `GET /api/pagina` ya es público y está cacheado; se reabre si su tamaño crece mucho. |

## Consecuencias

- Positivas: todos los gimnasios se ven profesionales sin trabajo extra; DARE prueba el caso extremo (oscuro + lima).
  Los componentes nuevos (`MarcoPublico`, `MarcoInterno`, `MapaMuscular`, `Icono`) se reusan en la Fase 2.
- Negativas / deuda: el tema se baja con la página completa (unos KB); el mapa es esquemático (no anatómico
  exacto); falta una prueba visual automática en la CI con los tres temas (hoy se revisa con capturas a mano).

## Cuándo revisar esta decisión (umbral)

- Si un gimnasio necesita algo que dos presets (claro/oscuro) no cubren, se agrega un preset, nunca CSS libre.
- Si `GET /api/pagina` supera ~50 KB, se crea `GET /api/gimnasio/tema`.
- Si se agregan músculos a la tabla `musculo`, el test `MapaMuscular` falla hasta dibujar su zona.
