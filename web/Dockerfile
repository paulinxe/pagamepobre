# ─── Stage: builder ────────────────────────────────────────────────────────────
# Runs npm ci + vite build. Output in /build/dist consumed by the runtime stage.
FROM node:22-bookworm AS builder
ARG VITE_API_BASE=""
ENV VITE_API_BASE=${VITE_API_BASE}
WORKDIR /build
COPY package*.json .npmrc ./
RUN npm ci
COPY . .
RUN npm run build

# ─── Stage: dev ────────────────────────────────────────────────────────────────
# Vite dev server for source-mounted hot reload via docker compose --profile dev.
# Source is bind-mounted at /workspace; node_modules uses a named volume so
# the app user (BUILD_UID) can install packages without touching host files.
# Set BUILD_UID/BUILD_GID to match the host (via Compose args from HOST_UID/HOST_GID)
# so bind-mounted files are owned correctly on the host. Defaults: 10001.
FROM node:22-bookworm AS dev
ARG BUILD_UID=10001
ARG BUILD_GID=10001
RUN groupadd -g ${BUILD_GID} app && \
    useradd -u ${BUILD_UID} -g app -s /bin/sh -m app
WORKDIR /workspace
RUN chown app:app /workspace && \
    mkdir -p /workspace/node_modules && \
    chown app:app /workspace/node_modules
USER app
EXPOSE 5173
CMD ["sh", "-c", "npm install && npm run dev -- --host 0.0.0.0"]

# ─── Stage: runtime ────────────────────────────────────────────────────────────
# nginxinc/nginx-unprivileged: runs as UID 101, listens on port 8080 (no root).
# Serves the Vite static build output for production-shaped deployments.
FROM nginxinc/nginx-unprivileged:stable-alpine AS runtime
COPY --from=builder /build/dist /usr/share/nginx/html
EXPOSE 8080
