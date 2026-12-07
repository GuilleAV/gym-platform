# Origen de esta skill

- **Qué es:** "UI UX Pro Max", guía de diseño UI/UX con datos buscables (estilos, paletas, tipografías, reglas de
  accesibilidad y de UX, recomendaciones por stack, incluido Angular). La usa Claude al diseñar o revisar pantallas.
- **De dónde:** https://github.com/nextlevelbuilder/ui-ux-pro-max-skill, carpeta `.claude/skills/ui-ux-pro-max/`,
  commit `ad81b313fe9708039bde40a286605540bab736e9` (07/12/2026).
- **Licencia:** MIT (ver `LICENSE`). Se puede copiar y modificar conservando el aviso.
- **Qué se sacó:** `scripts/tests/` (los tests de la propia skill; no hacen falta para usarla).
- **Revisión de seguridad (07/12/2026):** los scripts que usa (`search.py`, `core.py`, `design_system.py`,
  `preview.py`, `reasoning_contract.py`) son Python con la librería estándar: no instalan nada ni se conectan a
  internet. Solo leen los CSV de `data/` y, si se les pide (`--persist`, `--preview`), escriben archivos en la carpeta
  que se indique.
- **Requisito:** Python 3.

## Cómo se usa en este proyecto

Las reglas del proyecto mandan sobre lo que sugiera la skill:

1. **Multi-gimnasio:** los colores y el logo salen del **tema de cada gimnasio** (ADR-0009). Las paletas de la skill
   sirven para elegir los colores por defecto, los neutros, los estados y para validar contraste, nunca para fijar los
   colores de un gimnasio en el código.
2. **Stack:** Angular 22 (`--stack angular`).
3. **Fuentes:** no cargarlas desde el CDN de Google Fonts (le pasaría la IP de cada visitante a un tercero, y es un
   dato personal): se descargan y se sirven desde nuestro propio dominio.
4. Lo que se decida (sistema de diseño) se guarda con un ADR en `docs/adr/`.

## Actualizarla

Bajar de nuevo la carpeta desde el repositorio original, volver a sacar `scripts/tests/`, revisar los cambios de los
scripts (que sigan sin conexiones ni instalaciones) y actualizar el commit de arriba.
