# syntax=docker/dockerfile:1
# The web app, built with Node and served by nginx, which also forwards /api to the Edge Gateway.
# Build context is the repository root (npm workspaces share one package-lock.json):
#   docker build -f apps/web/Dockerfile -t proctorlab/web .

FROM node:24-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
COPY packages/api-client/package.json packages/api-client/
COPY packages/ui/package.json packages/ui/
COPY apps/web/package.json apps/web/
RUN --mount=type=cache,target=/root/.npm npm ci --workspace apps/web --include-workspace-root=false
COPY packages packages
COPY apps/web apps/web
RUN npm run build --workspace apps/web

FROM nginx:1.30-alpine
COPY apps/web/docker/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /src/apps/web/dist /usr/share/nginx/html
