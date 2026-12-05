# syntax=docker/dockerfile:1
# Imagen del backend para producción (ADR-0011). Se arma en dos etapas:
#  1. "construccion": con el JDK completo y Maven, compila y arma el .jar.
#  2. la final: solo el JRE (sin compilador ni Maven) y el .jar. Más chica y con menos cosas que atacar.
# Los tests NO corren acá: los corre la CI antes (con Testcontainers, que no anda dentro de un docker build).

FROM eclipse-temurin:25-jdk AS construccion
WORKDIR /src
# Primero solo lo que define las dependencias: si no cambia el pom, Docker reutiliza esta capa y no las baja de nuevo.
COPY .mvn .mvn
COPY mvnw pom.xml ./
# Un reintento: si Maven Central tarda o corta una descarga, no falla todo el build por eso.
RUN chmod +x mvnw && (./mvnw -q -B dependency:go-offline || ./mvnw -B dependency:go-offline)
COPY src src
RUN ./mvnw -q -B package -DskipTests \
    && find target -maxdepth 1 -name '*.jar' ! -name '*-plain.jar' -exec cp {} app.jar \;

FROM eclipse-temurin:25-jre
# curl, solo para el healthcheck de Docker.
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 --home /app gimnasio \
    && mkdir -p /datos/media && chown gimnasio /datos/media
WORKDIR /app
COPY --from=construccion /src/app.jar app.jar
# Nunca como root: si alguien lograra ejecutar código en la app, no sería dueño del contenedor.
USER 10001
# La memoria de Java se adapta al límite del contenedor (75 %), y si se queda sin memoria se reinicia en vez de
# quedar colgada a medias.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError" \
    GYM_MEDIA_PATH=/datos/media
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
