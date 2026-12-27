# syntax=docker/dockerfile:1.7
FROM node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY . .
RUN npx vite build && find dist -type f \( -name "*.js" -o -name "*.css" -o -name "*.svg" -o -name "*.html" -o -name "*.webmanifest" \) -size +1k -exec gzip -9 -k -n {} +

FROM nginxinc/nginx-unprivileged:1.29-alpine
USER root
RUN apk upgrade --no-cache
COPY nginx.conf nginx.site.conf nginx.api.conf /etc/nginx/
COPY --from=build /src/dist /usr/share/nginx/html
EXPOSE 8080
USER 101
