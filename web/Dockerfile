# ─── Stage: builder ────────────────────────────────────────────────────────────
# Runs npm ci + vite build. Output in /build/dist consumed by the runtime stage.
FROM node:22-bookworm AS builder
WORKDIR /build
COPY package*.json ./
RUN npm ci
COPY . .
RUN npm run build

# ─── Stage: dev ────────────────────────────────────────────────────────────────
# Vite dev server for source-mounted hot reload via docker compose --profile dev.
# Source is bind-mounted at /workspace; node_modules uses a named volume so
# the node user (UID 1000) can install packages without touching host files.
FROM node:22-bookworm AS dev
WORKDIR /workspace
RUN chown node:node /workspace
USER node
EXPOSE 5173
CMD ["sh", "-c", "npm install && npm run dev -- --host 0.0.0.0"]

# ─── Stage: runtime ────────────────────────────────────────────────────────────
# nginxinc/nginx-unprivileged: runs as UID 101, listens on port 8080 (no root).
# Serves the Vite static build output for production-shaped deployments.
FROM nginxinc/nginx-unprivileged:stable-alpine AS runtime
COPY --from=builder /build/dist /usr/share/nginx/html
EXPOSE 8080
