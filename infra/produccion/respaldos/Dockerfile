# syntax=docker/dockerfile:1
# Contenedor de backups (ADR-0011 §7): mysqldump (de la misma versión que el servidor) + restic.
# restic cifra, deduplica y comprime: cada noche solo viaja lo que cambió, y nadie que tenga los archivos del backup
# puede leerlos sin la clave.
FROM restic/restic:0.19.1 AS restic

FROM mysql:8.4.13
COPY --from=restic /usr/bin/restic /usr/local/bin/restic
COPY respaldar.sh restaurar.sh bucle.sh comun.sh /usr/local/bin/
RUN chmod +x /usr/local/bin/respaldar.sh /usr/local/bin/restaurar.sh /usr/local/bin/bucle.sh
# Sin el entrypoint de MySQL: este contenedor no es un servidor de base, solo usa sus herramientas.
ENTRYPOINT []
CMD ["bucle.sh"]
