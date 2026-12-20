FROM node:26.15.0-bookworm-slim@sha256:4a5807762790d6e489c993634938788d597859e636be4c5219f4f3690119ba2f AS build
WORKDIR /build
COPY package*.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY tsconfig.json index.html vite.config.ts ./
COPY src src
COPY public public
RUN npm run build

FROM caddy:2.11.9-alpine@sha256:003a97808e781aa9f7e75cc2f43d34d461099031faf5e20faefb9f61126836f0
# Drop the upstream executable's file capability. Only high ports are used.
RUN cp /usr/bin/caddy /usr/local/bin/luma-web && mkdir -p /data/caddy /config/caddy \
    && chown -R 10001:10001 /data /config
COPY --from=build /build/dist /srv/site
COPY caddy /etc/luma
WORKDIR /etc/luma
USER 10001:10001
EXPOSE 8080 8443
HEALTHCHECK --interval=15s --timeout=5s --retries=3 CMD wget -q -T 4 -O /dev/null http://127.0.0.1:8090/index.html || exit 1
ENTRYPOINT ["/usr/local/bin/luma-web","run","--adapter","caddyfile","--config"]
CMD ["Caddyfile"]
