# ADR-0009: La página pública de cada gimnasio

- **Estado:** Aceptado (2026-12-05)
- **Fecha:** 2026-12-05
- **Decisores:** GuilleAV (dueño del producto: decisión), con propuesta técnica de Claude
- **Requisitos:** WEB-01 (landing configurable), WEB-02 (galería), WEB-03 (enlaces de inscripción)
- **Se apoya en:** ADR-0004 (fotos), ADR-0005 (roles como datos), ADR-0003 (panel y "Entrar a Gym X")

## Contexto

Cada gimnasio necesita su página pública: la primera impresión de quien lo busca, desde donde se inscribe y la que
se comparte por WhatsApp e Instagram. Tiene que poder cambiarla gente que no programa, sin romper el diseño, y tiene
que funcionar igual para N gimnasios.

Lo ya decidido en la conversación con el dueño (04 y 05/12/2026):

- Camino "sin apuro": la página llega después del aislamiento, el panel, el alta de personal y las fotos.
- **Fotos y textos** los cambia un **diseñador**. **Colores y logo**, solo el superadmin.
- Hay diseñadores **de cada gimnasio** y también **de la plataforma** (atienden varios gimnasios).
- **El administrador del gimnasio no toca la página**: maneja el día a día.

## Decisión

### 1. Una sola página programada; el contenido son datos

No hay un sitio por gimnasio. Hay **una** página en Angular que se arma con los datos del gimnasio del dominio,
igual que el resto del sistema. Un arreglo o una mejora de diseño llega a todos los gimnasios a la vez.

| Dirección | Qué es |
|---|---|
| `/` | La página pública (sin sesión) |
| `/ingresar` | El ingreso (hoy está en `/`; se mueve) |
| `/inscripcion/alumno` | Preinscripción pública (WEB-03, paso 6: el botón "Inscribite" de la página lleva ahí) |
| `/recepcion`, `/personal`, `/fotos`… | Lo que ya existe, con sesión |

### 2. Bloques prediseñados, nunca HTML libre

El contenido es una lista ordenada de **bloques** de un catálogo que diseñamos nosotros. Cada bloque se puede
prender o apagar y tiene campos de texto y fotos:

| Bloque | Campos |
|---|---|
| Portada | Título, frase, texto del botón, 1 a 5 fotos (carrusel) |
| Quiénes somos | Texto, foto |
| Actividades | Tarjetas: nombre, descripción, foto |
| Horarios | Días y franjas |
| Planes y precios | Nombre, precio, qué incluye (cargado a mano hasta que exista el módulo comercial) |
| Profesores | Foto, nombre, especialidad |
| Galería | Fotos ordenadas (WEB-02) |
| Contacto | Dirección, mapa, WhatsApp, Instagram, horario de atención |

**Por qué no un editor libre (tipo Wix):**

- **Seguridad:** HTML libre abre la puerta al XSS (un script que roba la sesión de los visitantes). Los campos son
  texto plano; Angular lo muestra escapado.
- **Diseño:** siempre se ve bien en el celular, por donde entra la mayoría.
- **Soporte:** nadie "rompe" su página.

Un bloque nuevo es un componente nuevo, y lo ganan todos los gimnasios a la vez. **El catálogo va a crecer** (lo
anticipó el dueño): cada bloque es una pieza independiente (su validación en el backend y su componente en Angular),
así que sumar uno no toca a los demás.

### 3. El tema (colores y logo) separado del contenido

- **Tema:** logo, color principal y color secundario. **Solo el superadmin.**
- **Contenido:** los bloques con sus textos y fotos. **Los diseñadores y el superadmin.**

Son tablas y endpoints distintos, así que el permiso se controla en el backend y no depende de la pantalla.

### 4. Borrador, vista previa, publicar e historial

- Siempre hay un **borrador** y una versión **publicada**. Se edita el borrador; el público ve la publicada.
- **Vista previa** del borrador antes de publicar.
- **Publicar** congela el borrador como una versión nueva. Las anteriores quedan en el **historial** y se pueden
  restaurar ("volver a la de ayer").
- Queda auditado quién publicó y cuándo.

### 5. Quién puede qué

| Quién | Contenido (fotos y textos) | Tema (colores y logo) |
|---|---|---|
| Superadmin (desde "Entrar a Gym X", en **cualquier** gimnasio, sin asignación) | ✅ | ✅ |
| Diseñador del gimnasio (rol `DISENADOR`, ya existe) | ✅ su gimnasio | ❌ |
| Diseñador de la plataforma | ✅ los gimnasios donde entra | ❌ |
| Administrador del gimnasio | ❌ | ❌ |

**Diseñador de la plataforma:** una cuenta del panel (en `usuario_plataforma`) con rol `DISENADOR`. **Solo entra a
los gimnasios que el superadmin le asigna** (tabla de asignaciones en el catálogo). Entra con el mismo mecanismo de
"Entrar a Gym X" (pase de 60 segundos), pero la sesión adentro lleva **solo** el rol `DISENADOR`, no `ADMINISTRADOR`
ni `SUPERADMIN`. Queda auditado como `disenador-plataforma:<correo>`.

**El superadmin también diseña:** edita contenido y tema de cualquier gimnasio, sin asignación.

### 6. Datos y seguridad

- **En la base de cada gimnasio:** `pagina_version` (borrador, publicadas y archivadas; el contenido en JSON) y
  `pagina_tema` (logo y colores).
- **El backend valida el JSON bloque por bloque:** tipos conocidos, largos máximos, colores en `#RRGGBB`, URLs solo
  `https://` (redes) y fotos que existan, sean de **este** gimnasio, estén **listas** y sean **públicas**.
- **Una foto en uso no se borra:** borrarla desde *Fotos* avisa en qué bloque se usa.
- **Página publicada en memoria:** la versión publicada es igual para todos los visitantes. El backend la guarda en
  memoria por gimnasio y la renueva al publicar: mil visitas cuestan casi lo mismo que una.

### 7. SSR (renderizado en el servidor) para las páginas públicas, desde el principio

Hoy Angular arma la pantalla en el navegador. Para la página pública eso tiene dos problemas: Google y las vistas
previas de WhatsApp e Instagram ven una página vacía, y un celular lento muestra blanco uno o dos segundos.

**Decisión:** `@angular/ssr` con **renderizado híbrido por ruta**. `/` (y después `/inscripcion/*`) se arma en el
servidor y llega como HTML listo; después Angular la "hidrata" sin volver a dibujarla. El resto (recepción,
panel…) sigue armándose en el navegador.

- Etiquetas para compartir (Open Graph): título, descripción y foto de portada de cada gimnasio.
- **Costo:** en producción se suma un proceso Node (un contenedor más). Adelante, un proxy reverso manda `/api/**`
  al backend y el resto al servidor de Angular.
- **El gimnasio en el SSR:** cuando el servidor de Angular le pide datos al backend, tiene que llegar el dominio del
  visitante. El proxy reverso fija `X-Forwarded-Host` (sobrescribiendo lo que mande el visitante), y el backend
  confía en ese encabezado **solo** si viene de la red interna. Sin eso, cualquiera podría elegir el gimnasio con un
  encabezado inventado.
- **Código compatible con SSR:** nada de `window`, `document` ni `localStorage` directo en lo que se arma en el
  servidor.

**Ajuste al implementarlo (5D-2):**

- **Sin `X-Forwarded-Host`:** el servidor Node (`frontend/src/server.ts`) le pide los datos al backend por una
  dirección interna fija (`GYM_API_INTERNA`) y le reenvía **el header `Host`** del visitante, el mismo que usa el
  backend de siempre. El backend no cambió ni confía en ningún encabezado nuevo. (El `fetch` de Node ignora el
  `Host`, por eso la precarga usa `node:http`.) Requisito para producción: el proxy de adelante conserva el `Host`.
- **Angular no hace pedidos HTTP en el servidor:** `server.ts` trae gimnasio, bienvenida y página **sin cookies**
  y se los pasa a Angular (`REQUEST_CONTEXT`). Angular los deja en el HTML (`TransferState`) y el navegador los
  retoma sin volver a pedirlos. El HTML no lleva datos de ninguna persona: es igual para todos y se puede cachear.
- **`allowedHosts: ['*']`:** los dominios son N y viven en el catálogo. El control lo hacen el backend (404 a un
  dominio desconocido, y entonces no se arma nada), la dirección interna fija y una validación del formato del
  `Host`. Al arrancar, Angular avisa que `*` es riesgoso: es esperado.
- **Si el backend no responde** en 2 segundos, se manda la página vacía y el navegador la arma como antes.
- **Umbral de revisión:** si el SSR pasa de ~50 pedidos por segundo o el proceso Node supera ~300 MB, cachear el HTML
  de `/` por gimnasio en el proxy (con invalidación al publicar).

### 8. Entregas

| Entrega | Qué |
|---|---|
| 5A | Backend: tablas, validación por bloque, borrador / publicar / historial, tema, página publicada en memoria, permisos |
| 5B | La página pública en Angular (bloques, tema) y el ingreso pasa a `/ingresar` |
| 5C | El editor para el diseñador: bloques, campos, elegir fotos de la galería, vista previa, publicar, historial |
| 5D | Diseñadores de la plataforma (panel) y el tema; después, SSR + Open Graph |

**Ajuste al implementarlo (5D):** los **colores y el logo** se cambian desde el editor de la página, en una sección que
solo ve el superadmin (entra con "Entrar a Gym X"), y no desde un formulario del panel. Así el tema se guarda en la
base del gimnasio por el camino de siempre (el gimnasio sale del dominio) y no hace falta un endpoint del panel que
escriba en la base de otro gimnasio. El backend sigue negándoselo a cualquiera que no sea superadmin.

## Respuestas del dueño (2026-12-05)

1. **Diseñador de la plataforma:** solo entra a los gimnasios que el superadmin le **asigna**. El superadmin también
   diseña, en cualquier gimnasio.
2. **Bloques:** los 8 sirven; a futuro se van a agregar más.
3. **Gimnasio sin página publicada:** una portada mínima armada sola, con el nombre, el logo y el botón "Ingresar".

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| Un sitio aparte por gimnasio (WordPress, Wix…) | N sitios para mantener, otra cuenta y otro login, sin integración con la inscripción. |
| Editor libre con HTML | XSS, diseños rotos en el celular, soporte. |
| Sin SSR | Página vacía para Google y sin vista previa al compartir; agregarlo después obliga a revisar todo el código público. |
| Generar páginas estáticas al publicar | Bueno para sitios que cambian poco, pero suma un proceso de compilación por gimnasio y complica la vista previa. |

## Consecuencias

**Positivas**

- Un solo código para todas las páginas; las mejoras llegan a todos.
- El diseñador no puede romper la página ni tocar la marca.
- Página rápida y bien vista por Google y al compartir.

**Negativas / deuda asumida**

- Un proceso más en producción (el servidor de Angular para SSR).
- La flexibilidad tiene techo: algo fuera del catálogo de bloques requiere programar un bloque nuevo.

## Cuándo revisar esta decisión (umbral)

- Varios gimnasios piden diseños realmente distintos → sumar **plantillas** (conjuntos de estilos) además de colores.
- Un gimnasio quiere su **dominio propio** (`www.gimnasio.com.ar`) → validación por DNS y HTTPS automático.
- El SSR se vuelve un cuello de botella → caché del HTML por gimnasio en el proxy.
