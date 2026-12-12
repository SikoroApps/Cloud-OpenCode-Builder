FROM node:22-alpine

WORKDIR /app

ENV NODE_ENV=production \
    HOST=0.0.0.0 \
    PORT=8080 \
    CLOUD_DB_PATH=/data/cloud-opencode-backend.sqlite \
    CLOUD_WORKER_ENABLED=1 \
    CODING_ENGINE=auto

COPY package.json package-lock.json ./
COPY src ./src

RUN npm ci --omit=dev

# Real OpenCode coding agent used by the background worker. If a provider key is
# absent the executor falls back to the configured AI model planner.
RUN npm install -g opencode-ai@1.19.6

RUN mkdir -p /data && chown -R node:node /app /data

USER node

EXPOSE 8080

VOLUME ["/data"]

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:' + (process.env.PORT || 8080) + '/health').then(function (r) { process.exit(r.ok ? 0 : 1); }).catch(function () { process.exit(1); })"

CMD ["node", "--experimental-strip-types", "src/index.ts"]
