# syntax=docker/dockerfile:1
# Angular development server. node_modules is installed in a separate stage and
# copied into the runtime stage so it never lives in the final image layer twice.
FROM node:22-alpine AS deps
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci

FROM node:22-alpine
WORKDIR /app
COPY --from=deps /app/node_modules ./node_modules
COPY package.json angular.json tsconfig.json tsconfig.app.json tsconfig.spec.json ./
COPY proxy.conf.json ./
COPY src ./src
COPY public ./public
# The committed proxy targets localhost; in Docker the gateway is a sibling
# container. A container-specific proxy config is generated in the image.
RUN printf '%s\n' '{"\/api":{"target":"http:\/\/api-gateway:8080","secure":false,"changeOrigin":true}}' > proxy.docker.conf.json
EXPOSE 4200
HEALTHCHECK --interval=15s --timeout=5s --retries=10 --start-period=60s \
  CMD node -e "fetch('http://localhost:4200').then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))"
CMD ["npm", "run", "start", "--", "--host", "0.0.0.0", "--port", "4200", "--proxy-config", "proxy.docker.conf.json", "--disable-host-check"]
