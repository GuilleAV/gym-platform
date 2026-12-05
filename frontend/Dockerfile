# syntax=docker/dockerfile:1
# Imagen del servidor de la página pública (SSR, ADR-0009) para producción (ADR-0011).
#  1. "construccion": instala las dependencias exactas (npm ci) y arma el build de Angular.
#  2. la final: solo Node y la carpeta dist. El servidor ya trae adentro todo lo que necesita (express incluido):
#     no hace falta node_modules.

FROM node:24-alpine AS construccion
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npm run build

FROM node:24-alpine
WORKDIR /app
ENV NODE_ENV=production PORT=4000
COPY --from=construccion /src/dist/frontend ./dist/frontend
# El usuario "node" viene en la imagen: nunca como root.
USER node
EXPOSE 4000
HEALTHCHECK --interval=30s --timeout=5s --retries=3 \
  CMD wget -q -O /dev/null --header "Host: salud.localhost" http://127.0.0.1:4000/ingresar || exit 1
CMD ["node", "dist/frontend/server/server.mjs"]
