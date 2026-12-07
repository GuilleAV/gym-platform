#!/usr/bin/env bash
# =============================================================================
# Prueba de despliegue (ADR-0011): levanta la plataforma de producción COMPLETA (Caddy, Node, Spring Boot, MySQL)
# con Docker Compose y la recorre por HTTPS, como lo haría un visitante. La corre la CI en cada PR.
#
# Lo que verifica:
#   - Las imágenes se arman y los contenedores arrancan sanos.
#   - Las tareas "migrar" y "crear-superadmin" funcionan.
#   - HTTPS a pedido: un gimnasio creado desde el panel obtiene su certificado sin tocar nada; un dominio ajeno, no.
#   - La página pública llega armada desde el servidor (SSR) y la API responde por el mismo dominio.
#   - Los correos salen con enlaces https:// (el backend entiende que está detrás de Caddy).
#   - Lo que no tiene que verse desde afuera no se ve (MySQL, la pregunta de los certificados).
#
# Uso local (con Docker): bash infra/produccion/probar-despliegue.sh
# =============================================================================
set -euo pipefail
cd "$(dirname "$0")"

DC=(docker compose -f docker-compose.yml -f ci.override.yml)
PANEL=admin.plataforma.test
GYM=gym-ci.plataforma.test
TRABAJO=$(mktemp -d)
FALLAS=0

clave() { openssl rand -hex 24; }

limpiar() {
  if [ "$FALLAS" -ne 0 ] || [ "${1:-}" = "error" ]; then
    echo "::group::Logs de los contenedores"
    "${DC[@]}" logs --tail=150 || true
    echo "::endgroup::"
  fi
  "${DC[@]}" --profile tareas down -v --remove-orphans >/dev/null 2>&1 || true
  rm -f .env
  # El repositorio local de backups lo escribió el contenedor como root: hace falta sudo para borrarlo.
  rm -rf "$TRABAJO" 2>/dev/null || sudo rm -rf "$TRABAJO" 2>/dev/null || true
}
trap 'limpiar error' ERR

ok()  { echo "  ✓ $1"; }
mal() { echo "  ✗ $1"; FALLAS=$((FALLAS + 1)); }
verificar() { local nombre=$1; shift; if "$@"; then ok "$nombre"; else mal "$nombre"; fi; }

# --- 1. Configuración de prueba (claves al azar, nunca las de un servidor real) -----------------------
cat > .env <<CONF
GYM_PANEL_HOST=$PANEL
GYM_CORREO_ACME=ci@plataforma.test
GYM_CERTIFICADOS_LOCALES=local_certs
MYSQL_ROOT_PASSWORD=$(clave)
GP_APP_DB_PASSWORD=$(clave)
GP_APROVISIONADOR_DB_PASSWORD=$(clave)
GYM_DB_PARAMS=sslMode=PREFERRED&allowPublicKeyRetrieval=true
GYM_CLAVE_MAESTRA=$(openssl rand -base64 32)
GYM_ALTCHA_CLAVE=$(clave)
MAIL_HOST=mailpit
MAIL_PORT=1025
MAIL_AUTENTICAR=false
MAIL_STARTTLS=false
GYM_CORREO_REMITENTE=no-responder@plataforma.test
GYM_ALERTAS_EMAIL=
GYM_RESPALDO_CLAVE=$(clave)
GP_RESPALDO_DB_PASSWORD=$(clave)
GYM_RESPALDOS_CARPETA=$TRABAJO/respaldos-local
GYM_RESPALDO_EXTERNO=rest:http://respaldo-externo:8000/gimnasio
CONF
chmod 600 .env

# --- 2. Armar y arrancar, en el orden de un despliegue real ------------------------------------------
echo "Armando las imágenes…"
"${DC[@]}" --profile tareas build --quiet
"${DC[@]}" up -d --wait mysql mailpit respaldo-externo
echo "Tareas de instalación…"
"${DC[@]}" --profile tareas run --rm migrar
"${DC[@]}" --profile tareas run --rm -e GYM_TAREA_EMAIL=duenio@plataforma.test -e GYM_TAREA_CLAVE=clave-ci-1234 crear-superadmin
"${DC[@]}" up -d --wait backend frontend caddy respaldos
echo "Contenedores arriba."

# Caddy firma con su propia autoridad en la CI: se le pide su certificado raíz para verificar HTTPS de verdad
# (sin -k / --insecure). Se fuerza a crearlo con un primer pedido al panel.
https() { local host=$1; shift; curl -s --max-time 20 --resolve "$host:443:127.0.0.1" --cacert "$TRABAJO/raiz.crt" "$@"; }
curl -sk --max-time 20 --resolve "$PANEL:443:127.0.0.1" -o /dev/null "https://$PANEL/api/panel/sesion/csrf" || true
"${DC[@]}" cp caddy:/data/caddy/pki/authorities/local/root.crt "$TRABAJO/raiz.crt"

echo "Recorrido:"
# --- 3. El panel: ingresar como superadmin y crear un gimnasio ---------------------------------------
JAR="$TRABAJO/cookies"
token() { awk '$6 == "__Host-XSRF-TOKEN" { print $7 }' "$JAR" | tail -1; }
https "$PANEL" -c "$JAR" -o /dev/null "https://$PANEL/api/panel/sesion/csrf"
codigo=$(https "$PANEL" -b "$JAR" -c "$JAR" -o /dev/null -w '%{http_code}' -X POST "https://$PANEL/api/panel/sesion/ingresar" \
  -H "X-XSRF-TOKEN: $(token)" -H 'Content-Type: application/json' -d '{"email":"duenio@plataforma.test","clave":"clave-ci-1234"}')
verificar "el superadmin creado con la tarea entra al panel por HTTPS ($codigo)" test "$codigo" = 204
https "$PANEL" -b "$JAR" -c "$JAR" -o /dev/null "https://$PANEL/api/panel/sesion/csrf"   # el CSRF cambia al ingresar
codigo=$(https "$PANEL" -b "$JAR" -c "$JAR" -o "$TRABAJO/alta.json" -w '%{http_code}' -X POST "https://$PANEL/api/panel/gimnasios" \
  -H "X-XSRF-TOKEN: $(token)" -H 'Content-Type: application/json' \
  -d "{\"slug\":\"gym-ci\",\"nombre\":\"Gym CI\",\"dominio\":\"$GYM\",\"emailAdministrador\":\"ana@gym-ci.test\",\"nombreAdministrador\":\"Ana\"}")
verificar "crea un gimnasio desde el panel ($codigo)" test "$codigo" = 201

# --- 4. El gimnasio nuevo: certificado a pedido, página armada en el servidor y API ------------------
verificar "el gimnasio nuevo tiene HTTPS sin tocar la configuración" \
  https "$GYM" -o "$TRABAJO/portada.html" "https://$GYM/"
verificar "la página pública llega armada desde el servidor (SSR)" grep -qE 'class="nombre"[^>]*>Gym CI<' "$TRABAJO/portada.html"
verificar "…con los datos para el navegador (TransferState)" grep -q 'id="ng-state"' "$TRABAJO/portada.html"
api_del_gimnasio() { https "$GYM" "https://$GYM/api/gimnasio" | grep -q '"slug":"gym-ci"'; }
verificar "la API responde por el mismo dominio" api_del_gimnasio
https "$GYM" -D "$TRABAJO/encabezados.txt" -o /dev/null "https://$GYM/ingresar"
verificar "manda Strict-Transport-Security" grep -qi '^strict-transport-security: max-age=31536000' "$TRABAJO/encabezados.txt"
sin_server() { ! grep -qi '^server:' "$TRABAJO/encabezados.txt"; }
verificar "no anuncia qué servidor es" sin_server

# --- 5. Correo: el enlace de la invitación es https:// en el dominio del gimnasio -------------------
sleep 2
curl -s "http://127.0.0.1:8025/api/v1/search?query=to:ana@gym-ci.test" > "$TRABAJO/correos.json"
id=$(sed -n 's/.*"ID":"\([^"]*\)".*/\1/p' "$TRABAJO/correos.json" | head -1)
curl -s "http://127.0.0.1:8025/api/v1/message/$id" > "$TRABAJO/correo.json" || true
verificar "la invitación del administrador llega con un enlace https://$GYM/bienvenida" \
  grep -q "https://$GYM/bienvenida#t=" "$TRABAJO/correo.json"

# --- 6. Lo que NO tiene que pasar -------------------------------------------------------------------
dominio_ajeno_sin_certificado() { ! https otro.plataforma.test -o /dev/null "https://otro.plataforma.test/"; }
verificar "un dominio que no es de ningún gimnasio no obtiene certificado" dominio_ajeno_sin_certificado
codigo=$(https "$PANEL" -o /dev/null -w '%{http_code}' "https://$PANEL/api/panel/tls/permitido?domain=$GYM")
verificar "la pregunta de los certificados no se puede hacer desde internet ($codigo)" test "$codigo" = 404
codigo=$(curl -s --max-time 10 --resolve "$GYM:80:127.0.0.1" -o /dev/null -w '%{http_code} %{redirect_url}' "http://$GYM/ingresar")
redirige_a_https() { [[ "$codigo" =~ ^30[18]\ https://$GYM/ingresar$ ]]; }
verificar "http:// redirige a https:// ($codigo)" redirige_a_https
mysql_cerrado() { ! (exec 3<>/dev/tcp/127.0.0.1/3306) 2>/dev/null; }
verificar "MySQL no se publica hacia afuera" mysql_cerrado

# --- 7. Volver a correr las tareas no rompe nada (cada actualización corre "migrar") ------------------
verificar "volver a migrar no rompe nada" "${DC[@]}" --profile tareas run --rm migrar

# --- 8. Backups: respaldar, romper todo, restaurar (ADR-0011 §7) -------------------------------------
echo "Backups:"
raiz_mysql() { "${DC[@]}" exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N -B -e "$0"' "$1"; }
BASE=$(raiz_mysql "SELECT c.nombre_bd FROM gym_platform.gimnasio_conexion c JOIN gym_platform.gimnasio g ON g.id = c.gimnasio_id WHERE g.slug = 'gym-ci'")
"${DC[@]}" exec -T backend sh -c 'echo "foto de prueba" > /datos/media/marca-ci.txt'

verificar "el backup sale bien (bases + fotos, a los dos repositorios)" "${DC[@]}" exec -T respaldos respaldar.sh
instantaneas() { "${DC[@]}" exec -T -e RESTIC_REPOSITORY="$1" respaldos sh -c 'RESTIC_PASSWORD="$GYM_RESPALDO_CLAVE" restic snapshots --json' | grep -o '"id"' | wc -l; }
local_ok() { [ "$(instantaneas /respaldos)" -ge 1 ]; }
externo_ok() { [ "$(instantaneas rest:http://respaldo-externo:8000/gimnasio)" -ge 1 ]; }
verificar "hay una instantánea en el repositorio local" local_ok
verificar "hay una instantánea en el repositorio externo" externo_ok
cifrado() { ! sudo grep -rqa "ana@gym-ci.test" "$TRABAJO/respaldos-local"; }
verificar "el backup está cifrado (no se lee un correo en los archivos)" cifrado

# El desastre: se pierden la base del gimnasio, su usuario de MySQL y una foto.
raiz_mysql "DROP DATABASE \`$BASE\`; DROP USER '${BASE}_app'@'%';"
"${DC[@]}" exec -T backend rm -f /datos/media/marca-ci.txt
api_rota() { ! https "$GYM" -f -o /dev/null "https://$GYM/api/gimnasio/bienvenida"; }
verificar "sin su base, el gimnasio deja de andar (el desastre es real)" api_rota

"${DC[@]}" --profile tareas run --rm restaurar restaurar.sh externo --confirmo
"${DC[@]}" --profile tareas run --rm migrar
"${DC[@]}" restart backend >/dev/null
"${DC[@]}" up -d --wait backend >/dev/null
verificar "después de restaurar desde el repositorio externo, el gimnasio vuelve a andar" api_del_gimnasio
admin_restaurado() { [ "$(raiz_mysql "SELECT COUNT(*) FROM \`$BASE\`.usuario WHERE email = 'ana@gym-ci.test'")" = "1" ]; }
verificar "los datos del gimnasio volvieron (su administradora)" admin_restaurado
foto_restaurada() { "${DC[@]}" exec -T backend grep -q "foto de prueba" /datos/media/marca-ci.txt; }
verificar "las fotos volvieron" foto_restaurada
ingreso_tras_restaurar() {
  https "$PANEL" -c "$JAR" -o /dev/null "https://$PANEL/api/panel/sesion/csrf"
  [ "$(https "$PANEL" -b "$JAR" -c "$JAR" -o /dev/null -w '%{http_code}' -X POST "https://$PANEL/api/panel/sesion/ingresar" \
    -H "X-XSRF-TOKEN: $(token)" -H 'Content-Type: application/json' -d '{"email":"duenio@plataforma.test","clave":"clave-ci-1234"}')" = 204 ]
}
verificar "el superadmin sigue entrando al panel" ingreso_tras_restaurar

trap - ERR
if [ "$FALLAS" -ne 0 ]; then
  echo "$FALLAS verificación(es) fallaron."
  limpiar
  exit 1
fi
echo "Despliegue verificado."
limpiar
