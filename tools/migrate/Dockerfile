FROM node:22-bookworm-slim
WORKDIR /app
COPY package*.json ./
RUN npm install --omit=dev --no-audit --no-fund
COPY --chown=node:node src ./src
USER node
CMD ["node", "--require", "/app/runtime.cjs", "src/index.js"]
