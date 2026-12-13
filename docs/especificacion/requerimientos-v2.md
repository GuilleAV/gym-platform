# Sistema integral de gimnasios — Requerimientos funcionales y reglas de negocio

> Especificación consolidada · Plataforma multi-gimnasio · **Versión 2.0 · 21/11/2026**
> Convertido a Markdown desde `Gimnasio_Requerimientos_Integrales_v2.docx` (13/12/2026). El contenido es el del original.
> Las decisiones posteriores (ADRs en `docs/adr/` y la revisión en `docs/revision/`) **prevalecen** sobre este documento.

**Estado:** Especificación preliminar para análisis, presupuesto y desarrollo. No equivale a aprobación legal ni fiscal.

Contexto: producto propio, multi-gimnasio, escalable, SaaS y despliegue local; ejemplo con gym_platform, gym_001 y gym_002.

## 1. Propósito, alcance y premisas

Producto propio para comercializar a distintos gimnasios. La primera demostración será con datos ficticios y luego un posible piloto. El alcance funcional consolidado proviene de las decisiones conversadas; este documento diferencia decisiones aceptadas de propuestas y funciones de etapa futura.

Ejemplo de referencia: Gym Norte (gym_001; gym-norte.ejemplo.com) y Power Fit (gym_002; power-fit.ejemplo.com). Dominios, nombres y datos son ficticios.

## 2. Decisiones arquitectónicas confirmadas

- Un monolito modular Spring Boot + Angular/PWA + MySQL, con separación de puertos/adaptadores en procesos complejos.
- gym_platform administra altas, URLs, licencias y configuraciones de plataforma; cada gimnasio tiene base aislada con esquema operativo común.
- SaaS y despliegue local soportados con el mismo código; no se promete operación offline para servicios de terceros.
- Superadministrador realiza configuración inicial de módulos, grupos, permisos y vistas; administrador del gimnasio opera su organización.
- La aprobación del registro es doble: visto bueno de preinscripción y revisión de ficha completa, seguida de habilitación.
- El catálogo incluye ejercicios base y ejercicios propios; biblioteca multimedia compartida con videos privados.
- El producto debe quedar preparado para emitir facturas electrónicas por gimnasio, aunque su integración fiscal llegue en fase posterior.

## 3. Actores y responsabilidades

| Actor | Facultades principales |
|---|---|
| Superadministrador plataforma | Alta de gimnasios, dominios, licencias, plantillas, configuración inicial, operación técnica auditada. |
| Administrador gimnasio | Revisar inscripciones, habilitar cuentas, gestionar empleados/alumnos, planes, pagos y vistas según permiso. |
| Recepción | Cargar alumnos, controlar ingresos y cobros dentro de permisos asignados. |
| Profesor | Marcar presencia, crear rutinas, registrar clases y videos, gestionar alumnos asignados. |
| Alumno | Consultar rutina/progreso, registrar series propias, reservar y abonar según plan. |
| Terminal kiosco | Dispositivo controlado de lectura y edición temporal, nunca superusuario. |
| Servicios externos | Mercado Pago, email, eventual ARCA y molinetes. |

## 4. Catálogo de requerimientos

### Plataforma y multi-gimnasio

- **PLA-01 · ABM de gimnasios [CONFIRMADO; NÚCLEO].** La plataforma registra gimnasios, URL pública, dominios válidos, licencia, modalidad y estado; cada gimnasio posee ID global.
- **PLA-02 · Bases independientes [CONFIRMADO; NÚCLEO].** gym_platform cataloga clientes; gym_001 y gym_002 conservan de manera aislada las operaciones y datos de cada gimnasio.
- **PLA-03 · Alta automatizada [CONFIRMADO; NÚCLEO].** Crear base, credencial restringida, migraciones, configuración de grupo base e invitación de administrador; proceso idempotente.
- **PLA-04 · SaaS y local [CONFIRMADO; NÚCLEO].** Un mismo producto admite instalación centralizada o local; el funcionamiento sin Internet depende del despliegue y funciones externas.
- **PLA-05 · Panel superadministrador [CONFIRMADO; NÚCLEO].** ABM de gimnasios, dominios, planes de software, módulos, licencias, auditoría y monitoreo; soporte excepcional auditado.

### Página pública

- **WEB-01 · Landing configurable [CONFIRMADO; NÚCLEO].** El administrador autorizado cambia textos, secciones, llamadas a la acción, principales, carrusel y fotos.
- **WEB-02 · Galería y multimedia institucional [CONFIRMADO; NÚCLEO].** Ordenar, subir, publicar/despublicar imágenes, optimización, permisos y trazabilidad.
- **WEB-03 · Enlaces diferenciados [CONFIRMADO; NÚCLEO].** Inscripción pública de alumno y postulación de profesor; enlace resuelve gimnasio por dominio validado.

### Inscripción

- **INS-01 · Preinscripción [CONFIRMADO; NÚCLEO].** Formulario inicial mínimo; evita pedir datos médicos sensibles a quien solo está interesado.
- **INS-02 · Doble aprobación [CONFIRMADO; NÚCLEO].** Aprobación inicial → email de invitación → completar ficha → segunda revisión → activación final.
- **INS-03 · Corrección o rechazo [CONFIRMADO; NÚCLEO].** Administración solicita correcciones, rechaza o aprueba, guardando motivo, actor, fecha y versión.
- **INS-04 · Invitación segura [CONFIRMADO; NÚCLEO].** Email con token aleatorio de un uso, corto vencimiento, hash en BD, limitación de intentos y reenvío controlado.
- **INS-05 · Asignación automática [CONFIRMADO; NÚCLEO].** Tras aprobación final, se activa grupo ALUMNO o PROFESOR según tipo; el solicitante nunca se asigna rol.
- **INS-06 · Registro presencial [CONFIRMADO; NÚCLEO].** Personal autorizado puede cargar preinscripciones internas sujetas a mismas validaciones.

### Seguridad y permisos

- **SEG-01 · Grupos y permisos [CONFIRMADO; NÚCLEO].** RBAC por grupos, múltiples grupos por usuario, excepciones explícitas y denegación por defecto.
- **SEG-02 · Autorización real [CONFIRMADO; NÚCLEO].** Menú Angular refleja permisos; backend autoriza cada operación y cada recurso, independientemente del enlace.
- **SEG-03 · Configuración inicial central [CONFIRMADO; NÚCLEO].** El proveedor/superadministrador define módulos, grupos, permisos y vistas durante el alta del gimnasio, con plantillas.
- **SEG-04 · Configuración de vistas [CONFIRMADO; NÚCLEO].** Secciones/campos habilitables por gimnasio (p.ej. salud), sin permitir desactivar obligaciones legales ni el control de acceso backend.
- **SEG-05 · Credenciales y sesiones [CONFIRMADO; NÚCLEO].** Passwords solo hash Argon2id o alternativa aprobada, nunca texto plano; cookies HttpOnly/Secure/SameSite, CSRF, MFA admin propuesto.
- **SEG-06 · Restablecimiento de contraseña [CONFIRMADO; NÚCLEO].** Enlace temporario de un uso; el administrador no visualiza contraseñas.
- **SEG-07 · Trazabilidad [CONFIRMADO; NÚCLEO].** Auditoría inmutable lógica para permisos, aceptación legal, pagos, rutina, acceso y aprobación.

### Alumnos

- **ALU-01 · Ficha de alumno [CONFIRMADO; NÚCLEO].** Datos personales/contacto, membresía y objetivo; salud separada, mínima, confidencial y configurable según cumplimiento.

### Profesores

- **PRO-01 · Ficha de profesor [CONFIRMADO; NÚCLEO].** Perfil, formación, especialidades, horarios programados, presencia y habilitación administrativa.
- **PRO-02 · Asignación [CONFIRMADO; NÚCLEO].** Profesor fijo o disponible según plan/alumno; reemplazos autorizados.
- **PRO-03 · Capacidad [CONFIRMADO; NÚCLEO].** Máximo simultáneo configurable por plan, sesión o modalidad, incluido grupo y semi-personalizado.
- **PRO-04 · Asistencia profesor [CONFIRMADO; NÚCLEO].** Turno programado + fichaje por molinete o celular con controles, fuente y auditoría.

### Rutinas y multimedia

- **RUT-01 · Catálogo de ejercicios [CONFIRMADO; NÚCLEO].** Ejercicios precargados globales y ejercicios propios del gimnasio, con músculos principales y secundarios.
- **RUT-02 · Rutinas asignadas [CONFIRMADO; NÚCLEO].** Profesor crea rutinas por alumno con ejercicios, series, repeticiones, pesos sugeridos, descanso y vigencia/versiones.
- **RUT-03 · Registro real por serie [CONFIRMADO; NÚCLEO].** Alumno consigna kilos y repeticiones realizadas sin sobreescribir prescripción ni historial.
- **RUT-04 · Videos [CONFIRMADO; NÚCLEO].** Biblioteca compartida por gimnasio, privados de profesor y videos personalizados a alumno; enlaces externos seleccionados.
- **RUT-05 · Celular y kioscos [PROPUESTO; NÚCLEO].** PWA con sesión propia; kioscos muestran tarjetas de presentes sin nuevo login para lectura, edición mediante PIN temporal autorizado (PROPUESTO).
- **RUT-06 · Sincronización [CONFIRMADO; NÚCLEO].** Actualización casi en tiempo real kioscos/celular/profesor; control de concurrencia y cierre por inactividad.

### Accesos

- **ACC-01 · Check-in previo a molinete [CONFIRMADO; NÚCLEO].** QR dinámico en sede o terminal con identidad+PIN; apertura de la app sola no registra entrada.
- **ACC-02 · Check-out [CONFIRMADO; NÚCLEO].** Salida manual y cierre automático configurable; diferenciar salida comprobada de cierre estimado.
- **ACC-03 · Integración molinete [CONFIRMADO; FUTURO].** Adaptador futuro a dispositivo, eventos idempotentes y mínima dependencia de datos biométricos.
- **ACC-04 · Deudas y acceso [CONFIRMADO; NÚCLEO].** Reglas por gimnasio de bloqueo, tolerancia y excepciones auditadas; no bloquear por webhook no verificado.

### Sesiones y clases

- **SES-01 · Turnos [CONFIRMADO; NÚCLEO].** Clases con reserva y sin turno según plan/gimnasio; disponibilidad y capacidad verificadas.
- **SES-02 · Consumo de clase [CONFIRMADO; NÚCLEO].** Descontar sesión de paquete únicamente cuando profesor confirme que efectivamente se realizó.
- **SES-03 · Paquetes [CONFIRMADO; NÚCLEO].** Venta por número de clases y/o mes; vencimiento configurable por plan y condiciones congeladas al contratar.
- **SES-04 · Notificaciones [CONFIRMADO; NÚCLEO].** Avisar al profesor correspondiente cuando un alumno personalizado llegue o solicite atención.

### Comercial y pagos

- **COM-01 · Planes y membresías [CONFIRMADO; NÚCLEO].** Precio distinto para libre, personalizado, grupos y paquetes; derechos de acceso separados de la rutina.
- **COM-02 · Historial de precio [CONFIRMADO; NÚCLEO].** Cambios con vigencia; no modificar retroactivamente cuotas y paquetes; política masiva de aplicación por definir.
- **COM-03 · Cuotas y deuda [CONFIRMADO; NÚCLEO].** Cargos, vencimiento, pagos parciales, imputaciones, saldo y ajustes auditables.
- **COM-04 · Mercado Pago [CONFIRMADO; NÚCLEO].** Cobro a cuenta de cada gimnasio, webhooks verificados, idempotencia, reconciliación y devoluciones; suscripción futura.

### Facturación futura

- **FIS-01 · Módulo fiscal desacoplado [CONFIRMADO; FUTURO].** Preparar contratos de servicio para facturación sin mezclar factura con cuota, deuda o pago.
- **FIS-02 · Configuración fiscal por gimnasio [PROPUESTO; FUTURO].** CUIT, razón social, condición IVA, puntos de venta, certificados/secretos por emisor; responsabilidades fiscales individualizadas.
- **FIS-03 · Comprobantes y autorización [PROPUESTO; FUTURO].** Borrador → solicitar autorización ARCA → autorizado/rechazado; registrar número, tipo, CAE, vencimiento, XML/respuesta y contingencia.
- **FIS-04 · Ajustes y conciliación [PROPUESTO; FUTURO].** Notas de crédito/débito según reglas, vínculo con factura original, reintentos seguros e idempotencia.

### Legal y privacidad

- **LEG-01 · Documentos legales versionados [CONFIRMADO; NÚCLEO].** Términos alumno, profesor, licencia proveedor, privacidad, consentimiento salud e imagen separados y verificables.
- **LEG-02 · Revocaciones y acceso [CONFIRMADO; NÚCLEO].** Consentimientos opcionales revocables, registros protegidos, permisos por necesidad y conservación definida.

### Operación y escalabilidad

- **OPS-01 · Continuidad y backups [CONFIRMADO; NÚCLEO].** RPO/RTO medidos, backups cifrados fuera del servidor, pruebas de restauración, monitorización y plan ante Internet caído.
- **OPS-02 · Escalabilidad [CONFIRMADO; NÚCLEO].** Pools acotados por tenant, migraciones independientes, aprovisionamiento reproducible, monitoreo por gimnasio.

## 5. Reglas de negocio transversales

- **RN-01.** El ID de gimnasio o el subdominio identifica contexto, pero no autoriza acceso. El tenant se resuelve mediante dominio reconocido y sesión validada. Ante incertidumbre se deniega la operación.
- **RN-02.** El usuario posee estado independiente de inscripción, membresía y presencia. Una aprobación inicial no activa permisos operativos.
- **RN-03.** Cada alumno recibe grupo ALUMNO al aprobarse definitivamente; cada profesor recibe PROFESOR. No se seleccionan roles privilegiados desde formularios públicos.
- **RN-04.** Se permiten múltiples grupos y excepciones explícitas; cualquier denegación prevalece. Los módulos desactivados no se reactivan por permiso individual.
- **RN-05.** Entrar al gimnasio no consume una clase; solamente una confirmación idempotente del profesor registra el consumo.
- **RN-06.** Los paquetes conservan precio, sesiones y vencimiento pactados; cambios posteriores de plan no modifican contratos ya emitidos.
- **RN-07.** El peso sugerido por profesor no se sobrescribe con el peso efectivamente levantado por el alumno.
- **RN-08.** La salida automática de presencia no se presenta como salida real comprobada.
- **RN-09.** Los datos médicos se minimizan y protegen; un permiso visual no reemplaza control de acceso de backend y no se pueden desactivar requisitos legales.
- **RN-10.** Una cuota, un pago y una factura son entidades distintas: un cobro no implica por sí mismo un comprobante fiscal autorizado.
- **RN-11.** ARCA, Mercado Pago, correo y molinetes deben tratarse como adaptadores: errores externos no deben dejar estados contables inconsistentes.
- **RN-12.** Cada gimnasio es el emisor de sus comprobantes, con configuración fiscal y credenciales propias; el proveedor SaaS no factura las cuotas del gimnasio en su nombre sin un vínculo explícito y legalmente válido.

## 6. Parámetros configurables por gimnasio

| Área | Parámetros |
|---|---|
| Inscripción | Requisitos por tipo; documentos; invitación; revisión final. |
| Planes | Precio, cobro mensual/paquetes, vigencia y política de cambios. |
| Entrenamiento | Profesor fijo/disponible, cupo simultáneo, reserva, ausencias y cancelaciones. |
| Acceso | Tolerancia de deuda, bloqueos, excepciones, check-in y timeout. |
| Kioscos | Nombre público/alias, duración sesión PIN, información visible. |
| Contenido | Módulos, galería, videos aprobados y vistas configurables. |
| Facturación futura | Emisor, condición fiscal, punto de venta, comprobantes, correlatividad y credenciales ARCA. |

## 7. Fases sugeridas y límites

| Fase | Entrega |
|---|---|
| 0 - Fundaciones | gym_platform + 2 bases ficticias; enrutamiento seguro; Spring Security; pruebas de aislamiento; legales base. |
| 1 - Demo/MVP | Landing, inscripciones, ABM, ejercicios, rutinas, kiosco, móvil y registro de series. |
| 2 - Operación | Pagos, Mercado Pago, agenda, grupos, permisos, notificaciones y auditoría reforzada. |
| 3 - Comercial | Facturación electrónica ARCA, suscripciones recurrentes, molinetes e integraciones avanzadas. |

## 8. Requisitos no funcionales y criterios de aceptación

- **Seguridad:** HTTPS, hashes resistentes, permisos por recurso, secret manager, auditoría, aislamiento entre gimnasios y pruebas de penetración básicas.
- **Disponibilidad y respaldos:** definir RPO/RTO contractuales solo después de ejecutar restauraciones, documentar incidentes, copias remotas cifradas.
- **Escalabilidad:** no compartir accidentalmente sesiones, cachés, consultas o jobs entre tenants; límites de pools y almacenamiento por cliente.
- **Rendimiento:** cargar tablero de kioscos por gimnasio/presentes, videos mediante streaming y CDN cuando corresponda.
- **Observabilidad:** correlación por gimnasio sin filtrar información sensible, métricas y alertas de fallos por tenant.
- **Operación local:** definir límites claros cuando no hay Internet (ARCA y Mercado Pago requieren conectividad salvo mecanismos específicos permitidos).

## 9. Pendientes de producto que NO se consideran confirmados

- Regla exacta de aplicación de aumentos a alumnos existentes.
- Tolerancia y penalidad por cancelación/no-show de clase; duración de reservas.
- Duración exacta de PIN, cierre de kioscos y grado de exposición pública de tarjetas.
- Plan de suscripciones recurrentes Mercado Pago, comisiones y fiscalidad por gimnasio.
- Criterio concreto de facturación: cuándo se emite el comprobante por alta, cuota, cobro o servicio, con aprobación contable/legal.
- Quién podrá operar permisos una vez realizada la configuración inicial.
- Política exacta de backups, RPO, RTO, períodos de conservación y ubicación.

## 10. Fuentes oficiales de referencia (actualizar antes de la implementación fiscal)

- ARCA – Webservices de factura electrónica: https://www.arca.gob.ar/ws/documentacion/ws-factura-electronica.asp
- ARCA – Emisión y solicitud de autorización: https://www.arca.gob.ar/fe/emision-autorizacion/solicitud-autorizacion.asp
- ARCA – Comprobantes: https://www.arca.gob.ar/fe/emision-autorizacion/comprobantes.asp
- Ley 25.326 y Ley 24.240: normativa argentina aplicable a datos personales y consumo; revisar texto vigente y normativa local.

*Versión 2.0 • 21/11/2026 • Documento de trabajo*
