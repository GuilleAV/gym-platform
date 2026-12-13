# Sistema integral de gimnasios — Casos de uso

> Escenarios, actores, validaciones y excepciones · Gym Norte y Power Fit · **Versión 2.0 · 21/11/2026**
> Convertido a Markdown desde `Gimnasio_Casos_de_Uso_Integrales_v2.docx` (13/12/2026). El contenido es el del original.
> Las decisiones posteriores (ADRs en `docs/adr/` y la revisión en `docs/revision/`) **prevalecen** sobre este documento.
> Ejemplo: según ADR-0003, UC-08, UC-09 y UC-24 los puede ejecutar el superadmin **o** el administrador del gimnasio.

**Estado:** Especificación preliminar para análisis, presupuesto y desarrollo. No equivale a aprobación legal ni fiscal.

Contexto: producto propio, multi-gimnasio, escalable, SaaS y despliegue local; ejemplo con gym_platform, gym_001 y gym_002.

## 1. Convenciones

Cada UC representa un proceso funcional y sus puntos principales de control. No sustituye el detalle de endpoints ni las pruebas automatizadas. Los casos FUTURO definen contratos de extensión para implementar después.

## 2. Actores, contextos y frontera de confianza

Gym Norte usa gym_001; Power Fit usa gym_002. Ambos son tenants del catálogo central gym_platform. El gimnasio se determina por dominio previamente registrado más identidad y autorización verificada; la ruta/ID enviado por cliente no autoriza por sí solo.

## 3. Matriz de casos de uso

| ID | Caso | Actor | Base |
|---|---|---|---|
| UC-01 | Alta de gimnasio en plataforma | Superadministrador | gym_platform |
| UC-02 | Inscripción pública de alumno | Interesado | gym_001 |
| UC-03 | Postulación de profesor | Postulante | gym_002 |
| UC-04 | Primera aprobación | Administrador gimnasio | gym_001 |
| UC-05 | Activar invitación y completar ficha | Solicitante | gym_001 |
| UC-06 | Revisión final y habilitación | Administrador gimnasio | gym_001 |
| UC-07 | Inicio de sesión del alumno | Alumno | gym_001 |
| UC-08 | Configurar grupos y permisos | Superadministrador | gym_002 |
| UC-09 | Personalizar formulario de alumnos | Superadministrador | gym_002 |
| UC-10 | Crear plan y paquete | Administrador gimnasio | gym_001 |
| UC-11 | Aumentar precio | Administrador gimnasio | gym_001 |
| UC-12 | Emitir cuota y gestionar deuda | Administrador/Proceso | gym_001 |
| UC-13 | Cobrar con Mercado Pago | Alumno/Sistema | gym_001 |
| UC-14 | Check-in por QR dinámico | Alumno | gym_001 |
| UC-15 | Check-in por terminal táctil | Alumno | gym_002 |
| UC-16 | Consultar rutina en kiosco | Alumno | gym_001 |
| UC-17 | Registrar kilos y repeticiones | Alumno | gym_001 |
| UC-18 | Asignar rutina y video | Profesor | gym_001 |
| UC-19 | Agendar clase y asignar profesor | Alumno/Profesor | gym_002 |
| UC-20 | Solicitar clase sin turno | Alumno/Profesor | gym_001 |
| UC-21 | Confirmar clase realizada | Profesor | gym_001 |
| UC-22 | Marcar asistencia de profesor | Profesor / molinete | gym_001 |
| UC-23 | Salida del alumno | Alumno / proceso automático | gym_002 |
| UC-24 | Cambiar permisos de profesor | Superadministrador | gym_002 |
| UC-25 | Registrar consentimiento legal | Alumno/Profesor | gym_001 |
| UC-26 | Emitir factura electrónica [FUTURO] | Administrador / Sistema | gym_001 |
| UC-27 | Nota de crédito y devolución [FUTURO] | Administrador | gym_001 |
| UC-28 | Corte de Internet y recuperación | Sistema / encargado | gym_002 |
| UC-29 | Backup y restauración por gimnasio | Operador técnico | gym_001 |

## 4. Especificaciones de cada caso

### UC-01 — Alta de gimnasio en plataforma
- **Actor principal:** Superadministrador · **Base:** gym_platform
- **Precondiciones:** Se dispone de dominio, modalidad y licencia.
- **Flujo principal:** Registrar gimnasio; validar slug/dominio; aprovisionar gym_001; ejecutar migraciones; crear configuración base; enviar invitación a administrador.
- **Postcondiciones:** Gimnasio creado, aislado, auditable y pendiente/activo según comprobaciones.
- **Alternativas y errores:** Dominio duplicado; error de provisionamiento; rollback compensatorio; reintento idempotente.
- **Requisitos:** PLA-01, PLA-02, PLA-03

### UC-02 — Inscripción pública de alumno
- **Actor principal:** Interesado · **Base:** gym_001
- **Precondiciones:** Página de Gym Norte disponible.
- **Flujo principal:** Abrir /inscripcion/alumno; completar mínimos; aceptar aviso aplicable; sistema registra solicitud pendiente; avisa administrador.
- **Postcondiciones:** Solicitud registrada sin acceso operativo.
- **Alternativas y errores:** Campos inválidos; email repetido; abuso de formularios; dominio inexistente.
- **Requisitos:** WEB-03, INS-01

### UC-03 — Postulación de profesor
- **Actor principal:** Postulante · **Base:** gym_002
- **Precondiciones:** Página de Power Fit abierta.
- **Flujo principal:** Ingresar /inscripcion/profesor; completar perfil preliminar y formación; registrar solicitud; avisar administración.
- **Postcondiciones:** Postulación pendiente, sin rol operativo.
- **Alternativas y errores:** Documentos faltantes; email repetido; archivos inseguros.
- **Requisitos:** WEB-03, INS-01

### UC-04 — Primera aprobación
- **Actor principal:** Administrador gimnasio · **Base:** gym_001
- **Precondiciones:** Solicitud pendiente.
- **Flujo principal:** Abrir bandeja; revisar mínimos; aprobar etapa inicial; emitir invitación por correo.
- **Postcondiciones:** Solicitante puede completar ficha sin permisos de alumno/profesor.
- **Alternativas y errores:** Rechazo con motivo; envío fallido; enlace expirado y reenvío seguro.
- **Requisitos:** INS-02, INS-04

### UC-05 — Activar invitación y completar ficha
- **Actor principal:** Solicitante · **Base:** gym_001
- **Precondiciones:** Invitación válida.
- **Flujo principal:** Abrir link; validar token/email; establecer contraseña; completar datos y aceptar documentos pertinentes; enviar para revisión.
- **Postcondiciones:** Perfil pendiente de revisión final.
- **Alternativas y errores:** Token usado/vencido; guardar borrador; no pedir datos de salud si no corresponde.
- **Requisitos:** INS-04, LEG-01

### UC-06 — Revisión final y habilitación
- **Actor principal:** Administrador gimnasio · **Base:** gym_001
- **Precondiciones:** Perfil enviado y documentación disponible.
- **Flujo principal:** Revisar campos; pedir corrección o aprobar; sistema crea/activa cuenta y grupo correspondiente; correo de resultado.
- **Postcondiciones:** Cuenta habilitada según rol; membresía permanece en estado independiente.
- **Alternativas y errores:** Rechazo; validación documental negativa; modificación sensible posterior.
- **Requisitos:** INS-02, INS-05

### UC-07 — Inicio de sesión del alumno
- **Actor principal:** Alumno · **Base:** gym_001
- **Precondiciones:** Cuenta activa, email verificado.
- **Flujo principal:** Resolver gym por dominio; validar hash; crear sesión segura; evaluar permiso y pertenencia; mostrar menú propio.
- **Postcondiciones:** Acceso solo a recursos autorizados.
- **Alternativas y errores:** Usuario suspendido; claves incorrectas; riesgo de enumeración; correo repetido en otra BD.
- **Requisitos:** SEG-05, SEG-02

### UC-08 — Configurar grupos y permisos
- **Actor principal:** Superadministrador · **Base:** gym_002
- **Precondiciones:** Gimnasio registrado.
- **Flujo principal:** Cargar plantilla; habilitar módulos; definir roles y operaciones; añadir excepciones individuales; previsualizar; guardar con auditoría.
- **Postcondiciones:** Menú y autorización efectivos para Power Fit exclusivamente.
- **Alternativas y errores:** Intento de habilitar módulo no contratado; permisos incompatibles; invalidación de sesiones.
- **Requisitos:** SEG-01, SEG-03, SEG-04

### UC-09 — Personalizar formulario de alumnos
- **Actor principal:** Superadministrador · **Base:** gym_002
- **Precondiciones:** Módulos disponibles.
- **Flujo principal:** Desactivar apartado salud en Power Fit; conservar reglas sobre datos existentes; actualizar vistas/API/validaciones.
- **Postcondiciones:** Pantalla no solicita datos de salud y API rechaza operaciones no habilitadas.
- **Alternativas y errores:** Datos previos sujetos a retención legal; una obligación no puede ser desactivada.
- **Requisitos:** SEG-04, ALU-01

### UC-10 — Crear plan y paquete
- **Actor principal:** Administrador gimnasio · **Base:** gym_001
- **Precondiciones:** Permiso de planes.
- **Flujo principal:** Crear libre mensual y personalizado 8 clases; precio/vigencia; habilitar reserva y capacidad; publicar.
- **Postcondiciones:** Planes independientes con precio e historial.
- **Alternativas y errores:** Fechas superpuestas; valores inválidos; cambio no retroactivo.
- **Requisitos:** COM-01, SES-03

### UC-11 — Aumentar precio
- **Actor principal:** Administrador gimnasio · **Base:** gym_001
- **Precondiciones:** Plan existente.
- **Flujo principal:** Registrar nuevo precio y vigencia; elegir política aprobada; mostrar impacto; confirmar con auditoría.
- **Postcondiciones:** Historial preservado, cuotas previas intactas salvo ajuste autorizado.
- **Alternativas y errores:** Superposición fechas; política para contratos existentes no definida.
- **Requisitos:** COM-02

### UC-12 — Emitir cuota y gestionar deuda
- **Actor principal:** Administrador/Proceso · **Base:** gym_001
- **Precondiciones:** Membresía activa y calendario definido.
- **Flujo principal:** Generar cargo único por período; aplicar descuentos; calcular saldo y vencimiento; evaluar tolerancia.
- **Postcondiciones:** Deuda y acceso consistentes.
- **Alternativas y errores:** Cargo duplicado; pago parcial; ajuste; excepción temporal de ingreso.
- **Requisitos:** COM-03, ACC-04

### UC-13 — Cobrar con Mercado Pago
- **Actor principal:** Alumno/Sistema · **Base:** gym_001
- **Precondiciones:** Cuota abierta y medio habilitado.
- **Flujo principal:** Crear preferencia con referencia interna; alumno paga; recibir webhook; verificar firma y consultar pago; acreditar una vez; conciliar.
- **Postcondiciones:** Pago aplicado a cuota y saldo actualizado; recibo comercial si corresponde.
- **Alternativas y errores:** Webhooks duplicados/desordenados; rechazo; devolución; indisponibilidad.
- **Requisitos:** COM-04

### UC-14 — Check-in por QR dinámico
- **Actor principal:** Alumno · **Base:** gym_001
- **Precondiciones:** Alumno activo y QR emitido por dispositivo autorizado.
- **Flujo principal:** Escanear QR; validar identidad, código y tiempo; comprobar regla de deuda; abrir asistencia; notificar profesor si corresponde.
- **Postcondiciones:** Alumno figura como presente sin consumir clases.
- **Alternativas y errores:** QR caducado/compartido; deudas; intento remoto; duplicidad.
- **Requisitos:** ACC-01, ACC-04

### UC-15 — Check-in por terminal táctil
- **Actor principal:** Alumno · **Base:** gym_002
- **Precondiciones:** Terminal autorizada.
- **Flujo principal:** Identificar cuenta mediante dato público; validar PIN con limitador; comprobar membresía; registrar asistencia.
- **Postcondiciones:** Tarjeta del alumno aparece entre presentes.
- **Alternativas y errores:** PIN incorrecto; sesión de otra persona; terminal offline.
- **Requisitos:** ACC-01, RUT-05

### UC-16 — Consultar rutina en kiosco
- **Actor principal:** Alumno · **Base:** gym_001
- **Precondiciones:** Ingreso registrado; kiosco activo.
- **Flujo principal:** Buscar tarjeta por alias; abrir lectura limitada; consultar ejercicios, músculos y videos; volver a tablero.
- **Postcondiciones:** Rutina visible sin contraseña repetida.
- **Alternativas y errores:** Tarjeta no visible; datos privados ocultos; cerrar tras inactividad.
- **Requisitos:** RUT-05, RUT-04

### UC-17 — Registrar kilos y repeticiones
- **Actor principal:** Alumno · **Base:** gym_001
- **Precondiciones:** Sesión de entrenamiento y autorización temporal.
- **Flujo principal:** Ingresar PIN en kiosco o usar celular autenticado; modificar series reales; validar rango; guardar con versión; sincronizar vistas.
- **Postcondiciones:** Historial de peso real por serie; prescripción inalterada.
- **Alternativas y errores:** Edición concurrente; tiempo expirado; peso inválido.
- **Requisitos:** RUT-03, RUT-06

### UC-18 — Asignar rutina y video
- **Actor principal:** Profesor · **Base:** gym_001
- **Precondiciones:** Profesor habilitado; alumno asignado.
- **Flujo principal:** Elegir ejercicios; configurar series/reps/pesos; identificar músculos; añadir video propio/externo autorizado; guardar versión.
- **Postcondiciones:** Rutina publicada al alumno con su procedencia.
- **Alternativas y errores:** Video privado no autorizado; restricción física; archivo inválido.
- **Requisitos:** RUT-01, RUT-02, RUT-04

### UC-19 — Agendar clase y asignar profesor
- **Actor principal:** Alumno/Profesor · **Base:** gym_002
- **Precondiciones:** Paquete con sesiones; modalidad reservable.
- **Flujo principal:** Elegir fecha y profesor; validar horario, presencia futura y capacidad; confirmar reserva.
- **Postcondiciones:** Agenda actualizada, no se consumen clases todavía.
- **Alternativas y errores:** Sin cupos; profesor fijo ausente; cancelación.
- **Requisitos:** SES-01, PRO-02, PRO-03

### UC-20 — Solicitar clase sin turno
- **Actor principal:** Alumno/Profesor · **Base:** gym_001
- **Precondiciones:** Alumno presente con derecho vigente.
- **Flujo principal:** Registrar solicitud; identificar profesor disponible y presente; asignar respetando cupo; notificar.
- **Postcondiciones:** Sesión pendiente/en progreso.
- **Alternativas y errores:** Ningún profesor disponible; reemplazo; alumno se retira.
- **Requisitos:** SES-01, PRO-04

### UC-21 — Confirmar clase realizada
- **Actor principal:** Profesor · **Base:** gym_001
- **Precondiciones:** Clase iniciada y con paquete válido.
- **Flujo principal:** Profesor registra fin; confirma realización; sistema aplica consumo una única vez y audita.
- **Postcondiciones:** Saldo de clases disminuye exactamente en una unidad.
- **Alternativas y errores:** Confirmación repetida; error transaccional; ajuste autorizado.
- **Requisitos:** SES-02

### UC-22 — Marcar asistencia de profesor
- **Actor principal:** Profesor / molinete · **Base:** gym_001
- **Precondiciones:** Turno y credenciales válidos.
- **Flujo principal:** Registrar llegada desde celular seguro o molinete; contrastar horario; actualizar presencia y disponibilidad.
- **Postcondiciones:** Presencia identificada por método y hora.
- **Alternativas y errores:** Doble marca; ausencia; falla de dispositivo; fichaje dudoso.
- **Requisitos:** PRO-04

### UC-23 — Salida del alumno
- **Actor principal:** Alumno / proceso automático · **Base:** gym_002
- **Precondiciones:** Asistencia abierta.
- **Flujo principal:** Registrar salida voluntaria mediante terminal/QR; o cierre programado con marca de estimación.
- **Postcondiciones:** Asistencia cerrada y estado distinguible.
- **Alternativas y errores:** Salida duplicada; olvido; jornada sobrepasada.
- **Requisitos:** ACC-02

### UC-24 — Cambiar permisos de profesor
- **Actor principal:** Superadministrador · **Base:** gym_002
- **Precondiciones:** Usuario y grupo existentes.
- **Flujo principal:** Consultar permisos efectivos; añadir video.editar como concesión o denegación; auditar; actualizar sesión.
- **Postcondiciones:** Excepción aplicada solo al profesor y gimnasio indicados.
- **Alternativas y errores:** Intento de elevar permisos más allá del módulo/condición de seguridad.
- **Requisitos:** SEG-01, SEG-07

### UC-25 — Registrar consentimiento legal
- **Actor principal:** Alumno/Profesor · **Base:** gym_001
- **Precondiciones:** Documento publicado.
- **Flujo principal:** Mostrar versión; registrar decisión específica y fecha; guardar prueba; procesar revocación si corresponde.
- **Postcondiciones:** Historial de aceptación/revocación disponible a personal autorizado.
- **Alternativas y errores:** No acepta consentimiento opcional; revisión por cambios de versión.
- **Requisitos:** LEG-01, LEG-02

### UC-26 — Emitir factura electrónica [FUTURO]
- **Actor principal:** Administrador / Sistema · **Base:** gym_001
- **Precondiciones:** Configuración fiscal correcta, operación facturable y conexión ARCA.
- **Flujo principal:** Generar borrador desde operación comercial; determinar tipo e impuestos; validar numeración; solicitar autorización en ARCA; persistir respuesta/CAE; generar PDF.
- **Postcondiciones:** Comprobante autorizado e inmutable; registrado contra la operación origen.
- **Alternativas y errores:** ARCA rechaza; timeout con respuesta incierta; reconsulta antes de reintentar; certificado vencido.
- **Requisitos:** FIS-01, FIS-02, FIS-03

### UC-27 — Nota de crédito y devolución [FUTURO]
- **Actor principal:** Administrador · **Base:** gym_001
- **Precondiciones:** Factura autorizada y causa válida.
- **Flujo principal:** Iniciar ajuste; asociar factura; solicitar autorización fiscal; separar devolución de dinero de ajuste fiscal; auditar.
- **Postcondiciones:** Ajuste trazable, con saldo conciliado.
- **Alternativas y errores:** Rechazo ARCA; devolución Mercado Pago no sincronizada; reintento controlado.
- **Requisitos:** FIS-04

### UC-28 — Corte de Internet y recuperación
- **Actor principal:** Sistema / encargado · **Base:** gym_002
- **Precondiciones:** Modalidad SaaS/local conocida y contingencia documentada.
- **Flujo principal:** Detectar caída; informar funciones inaccesibles; operar plan de contingencia autorizada; recuperar y conciliar eventos pendientes.
- **Postcondiciones:** No se inventan pagos, ingresos ni facturas durante la interrupción.
- **Alternativas y errores:** Conflicto de sincronización; reintento duplicado; datos no conciliados.
- **Requisitos:** OPS-01, PLA-04

### UC-29 — Backup y restauración por gimnasio
- **Actor principal:** Operador técnico · **Base:** gym_001
- **Precondiciones:** Backup cifrado y credenciales de emergencia.
- **Flujo principal:** Ejecutar política; guardar fuera del origen; verificar integridad; ensayar restaurar gym_001 sin afectar gym_002.
- **Postcondiciones:** RTO/RPO medidos; acta de restauración.
- **Alternativas y errores:** Backup corrupto; falta de permisos; corte durante restauración.
- **Requisitos:** OPS-01, OPS-02

## 5. Reglas verificables mediante pruebas de aceptación

1. Un alumno de gym_001 no puede leer ni modificar recursos de gym_002 aun manipulando ID, URL, body o token.
2. Una solicitud de profesor aprobada inicialmente no autoriza endpoints de profesor; solo la aprobación final activa su grupo.
3. Una clase confirmada dos veces descuenta una sola sesión; el reintento es idempotente.
4. Un webhook Mercado Pago duplicado no acredita dos pagos; el pago se verifica con el proveedor.
5. Cambiar el precio de un plan no altera importes de cuotas emitidas sin un ajuste auditable.
6. Un usuario sin permiso de salud no accede a los datos por API, aunque la vista haya ocultado el campo.
7. Editar kilos reales no sobrescribe kilos planificados ni historial de rutinas.
8. Una salida automática no registra una hora de salida física comprobada.
9. Un mismo evento de molinete no abre dos asistencias.
10. Ante timeout ARCA, el sistema verifica si existe comprobante autorizado antes de emitir uno nuevo.

*Versión 2.0 • 21/11/2026 • Documento de trabajo*
