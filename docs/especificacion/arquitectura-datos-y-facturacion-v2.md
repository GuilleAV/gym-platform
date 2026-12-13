# Sistema integral de gimnasios — Arquitectura, modelo de datos y evolución

> Diseño escalable con bases por gimnasio y preparación para facturación electrónica · **Versión 2.0 · 21/11/2026**
> Convertido a Markdown desde `Gimnasio_Arquitectura_Datos_y_Facturacion_v2.docx` (13/12/2026). El contenido es el del original.
> Las decisiones posteriores (ADRs en `docs/adr/` y la revisión en `docs/revision/`) **prevalecen** sobre este documento.
> Ejemplos: el stack vigente es el de ADR-0001 (Java 25, MySQL 8.4, no Java 21 / MySQL 8); el almacenamiento es el de
> ADR-0004 (disco local detrás de `AlmacenamientoArchivos`); el acceso del superadmin es el de ADR-0003 (corrige el §9).

**Estado:** Especificación preliminar para análisis, presupuesto y desarrollo. No equivale a aprobación legal ni fiscal.

Contexto: producto propio, multi-gimnasio, escalable, SaaS y despliegue local; ejemplo con gym_platform, gym_001 y gym_002.

## 1. Arquitectura objetivo

Monolito modular Spring Boot (Java 21), Angular/PWA, MySQL 8, WebSocket, Flyway, contenedores para despliegue, almacén de objetos para multimedia. Hexagonal de forma selectiva en dominios con lógica sustancial. Una sola versión del producto; dos modelos de despliegue: SaaS y local.

## 2. Topología de ejemplo

| Componente | Gym Norte | Power Fit |
|---|---|---|
| Identificador global | 1 | 2 |
| URL pública | gym-norte.ejemplo.com | power-fit.ejemplo.com |
| Base operativa | gym_001 | gym_002 |
| Permisos y usuarios | Solo gym_001 | Solo gym_002 |
| Videos privados | Aislados de Power Fit | Aislados de Gym Norte |
| CUIT/punto de venta futuro | Emisor fiscal propio | Emisor fiscal propio |

gym_platform mantiene gimnasio, gimnasio_dominio, conexion_ref, licencia, catalogo_modulos, plantilla_permisos, provisionamiento, version_schema y auditoria_plataforma. No contiene datos de salud ni transacciones de alumnos. Nunca guardar credenciales de BD en texto plano.

## 3. Secuencia segura de resolución del tenant

1. Recibir request HTTPS; resolver host contra lista de dominios válidos y normalizados.
2. Si autenticado, verificar que sujeto y sesión pertenecen al gimnasio del dominio; no confiar en gimnasioId enviado por Angular.
3. Resolver credencial específica de BD mediante referencia de secreto, sin exponerla al navegador.
4. Seleccionar pool/entidad JPA apropiado; limpiar contexto tenant al terminar request o job.
5. Comprobar autorización por operación y propiedad del recurso; registrar auditoría sin datos sensibles.
6. Denegar por defecto ante host, credenciales, módulo o configuración ambiguos.

## 4. Módulos backend y sus fronteras

| Módulo | Responsabilidad / API interna |
|---|---|
| plataforma | Tenants, dominios, licencias, altas y estado. |
| identidad | Usuarios, credenciales, invitaciones, roles y permisos. |
| inscripciones | Solicitudes, doble aprobación, documentos y correcciones. |
| alumnos | Ficha y configuraciones de tratamiento de datos. |
| profesores | Asignaciones, disponibilidad, agendas y presencia. |
| entrenamientos | Catálogo, rutinas, series objetivo, series reales, progreso. |
| multimedia | Videos, licencias, visibilidad, archivo o enlace. |
| acceso | Check-in, check-out, reglas de bloqueo, terminal y adaptadores molinete. |
| comercial | Planes, precio, membresías, paquetes, cargos, deuda. |
| pagos | Transacciones, imputación, Mercado Pago, conciliación. |
| facturacion | Emisor fiscal, comprobantes, autorizaciones, NC/ND, adaptador ARCA. |
| contenido | Página pública, textos, galerías. |
| notificaciones | Correo, avisos a profesores, eventos confiables. |
| auditoria | Cambios sensibles, evidencia legal y seguridad. |

## 5. Datos centrales vs. datos por gimnasio

### 5.1 gym_platform (catálogo)

| Entidad | Clave / comentario |
|---|---|
| gimnasio | id_global, nombre, slug, estado, modalidad |
| gimnasio_dominio | id, gimnasio_id, host_validado, tipo, activo |
| gimnasio_conexion | gimnasio_id, secret_ref, database_name, estado |
| modulo_catalogo | codigo, descripcion, tipo |
| gimnasio_modulo | gimnasio_id, modulo, habilitado |
| plantilla_grupo / plantilla_permiso | modelo inicial controlado por plataforma |
| licencia | vigencia, límites, contrato, estado |
| version_tenant | versión Flyway y fecha por BD |

### 5.2 gym_001 / gym_002 (esquema operativo igual)

- **Seguridad:** usuario · grupo · usuario_grupo · permiso · grupo_permiso · usuario_permiso · sesion · invitacion · auditoria_seguridad · configuracion_vista
- **Alta:** solicitud_registro · solicitud_revision · solicitud_documento · consentimiento_usuario · documento_legal_version
- **Personas:** alumno · profesor · profesor_horario · profesor_asistencia · profesor_ausencia · profesor_asignacion
- **Entrenamiento:** ejercicio · musculo · ejercicio_musculo · rutina · rutina_version · rutina_ejercicio · serie_planificada · sesion_entrenamiento · serie_realizada
- **Multimedia:** video · video_permiso · ejercicio_video · rutina_ejercicio_video · imagen_contenido
- **Accesos:** dispositivo_acceso · evento_acceso · asistencia_alumno · politica_acceso · excepcion_acceso
- **Comercial:** plan · plan_precio_historial · membresia · paquete_sesiones · movimiento_sesiones · clase · reserva · cuota · pago · pago_aplicacion · transaccion_mp · movimiento_cuenta
- **Fiscal futuro:** emisor_fiscal · punto_venta_fiscal · tipo_comprobante · comprobante_fiscal · comprobante_detalle · comprobante_impuesto · comprobante_relacion · solicitud_autorizacion · evento_fiscal

## 6. Facturación preparada desde el núcleo

**Importante: COBRO ≠ CUOTA ≠ FACTURA.** Una membresía genera cargos; un pago cancela total o parcialmente cargos; un comprobante fiscal documenta una operación conforme reglas tributarias. Su emisión puede depender de condiciones legales que se definan con contador.

1. Crear una interfaz de aplicación `FacturacionPort` capaz de emitir/anular mediante documentos correctivos y consultar estado, no atada a ARCA.
2. Permitir facturación futura bajo módulo habilitable; conservar identificadores estables de operación_origen, alumno, concepto y montos.
3. Definir emisor fiscal por gimnasio: razón social, CUIT, condición tributaria, certificados protegidos, puntos de venta y ambiente homologación/producción.
4. Modelo de comprobante inmutable al autorizarse: tipo, punto de venta, número, fecha, importes, impuestos, datos del receptor y autorización externa.
5. Separar estado local BORRADOR / PENDIENTE / AUTORIZADO / RECHAZADO / REQUIERE_CONCILIACION.
6. Usar clave de idempotencia y reconsulta en respuestas inciertas; nunca emitir automáticamente una segunda factura por timeout.
7. Controlar correlatividad y punto de venta bajo reglas ARCA y operaciones transaccionales; controlar concurrencia por gimnasio/emisor.
8. Notas de crédito/débito relacionadas con comprobantes autorizados; las devoluciones de Mercado Pago son procesos diferentes.
9. Consultar con contador tipos de comprobante, tratamiento IVA, facturación de membresías vs cobros, percepciones, exenciones y sujetos alcanzados.

## 7. Integraciones por adaptadores

| Puerto / adaptador | Reglas técnicas |
|---|---|
| PasarelaPago | Mercado Pago: idempotencia, verify webhook + consulta y conciliación. |
| FacturaElectronica | ARCA WSFEv1 u otro WS aplicable: homologación, certificados por CUIT y control de reintentos. |
| AccesoFisico | Molinete/QR/terminal: evento único, registro de método y consistencia. |
| Correo | Invitaciones y restablecimiento con links temporales; cola de entrega y reintento. |
| AlmacenamientoMedia | Objetos privados, firmas temporales de acceso y licencias de terceros. |

## 8. Desarrollo y despliegue escalable

- Base por tenant en la misma instancia MySQL durante etapa inicial, credenciales independientes por base; opción de instancias dedicadas si crece la demanda.
- Pools de conexión con límites por tenant, baja de pools inactivos y supervisión de conexiones globales.
- Flyway migra gym_platform y cada gym_XXX de forma controlada y registrando estado; fallas por tenant deben ser visibles.
- App stateless salvo sesiones administradas; si se escala horizontalmente, usar almacenamiento de sesiones compatible o afinidad bien documentada.
- Operaciones async por cola/outbox para email, notificaciones, facturación y webhooks; preservar tenant en trabajos en segundo plano.
- Archivos en almacenamiento externo con prefix por gimnasio y controles ACL; evitar compartir URLs privadas entre clientes.
- Backups separados por BD, cifrados, con restauración de prueba gym_001 sin alterar gym_002.
- Monitoreo de latencia, eventos de seguridad, jobs, inventario y facturación por gimnasio, sin exponer salud o credenciales.
- Configuración SaaS por dominios y local con un tenant; Mercado Pago/ARCA no se consideran offline automáticos.

## 9. Seguridad y cumplimiento

- Separación entre autenticación del usuario, autorización de operaciones y validación de pertenencia a gimnasio.
- Contraseñas con hash resistente; recuperación por token de un uso; PIN kiosco limitado y con vencimiento.
- Superadministrador no tiene lectura habitual de datos sensibles; acceso excepcional sujeto a necesidad, autorización y auditoría. *(Reemplazado por ADR-0003: el superadmin tiene acceso total, con MFA y auditoría.)*
- Alumnos y profesores: consentimientos versionados separados, privacidad, derechos de imagen, materiales audiovisuales y aceptación legal.
- La configuración de campos no debe permitir esconder de la validación del backend requisitos obligatorios por ley.
- Diferenciar dispositivos, sesiones de usuarios y eventos reales de ingreso para evitar suplantaciones.

## 10. Plan de validación técnica con dos gimnasios

1. Provisionar gym_001 y gym_002 y verificar migraciones idénticas.
2. Crear Juan alumno de Gym Norte y Laura profesora de Power Fit.
3. Intentar leer desde Gym Norte una rutina, cuota y video privado de Power Fit: debe fallar.
4. Simular invitación, doble aprobación y asignación dinámica de grupo.
5. Simular dos pagos duplicados y verificar una sola imputación.
6. Registrar clase personalizada dos veces y verificar descuento único.
7. Cambiar políticas de salud en gym_002 y verificar que no afectan gym_001.
8. Simular comprobantes fiscales en ambiente de prueba mediante adaptador falso y validar estados/duplicados antes de ARCA.
9. Probar restauración individual de gym_001 sin modificar gym_002.

## 11. Referencias verificadas y advertencias

- ARCA, documentación Webservices de factura electrónica: https://www.arca.gob.ar/ws/documentacion/ws-factura-electronica.asp
- ARCA, autorización y puntos de venta: https://www.arca.gob.ar/fe/emision-autorizacion/solicitud-autorizacion.asp
- ARCA, comprobantes y notas de ajuste: https://www.arca.gob.ar/fe/emision-autorizacion/comprobantes.asp

La implementación fiscal no debe iniciarse sin validar normativa vigente, ambiente de homologación y requisitos por CUIT con contador y documentación oficial.

*Versión 2.0 • 21/11/2026 • Documento de trabajo*
