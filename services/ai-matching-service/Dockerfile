FROM node:24-alpine AS build
WORKDIR /app
COPY services/ai-matching-service/package.json services/ai-matching-service/package-lock.json ./
RUN npm ci
COPY services/ai-matching-service/tsconfig.json ./
COPY services/ai-matching-service/src ./src
COPY services/ai-matching-service/prisma ./prisma
COPY services/ai-matching-service/prisma7.config.ts ./
COPY shared/proto/application_matching.proto ./proto/application_matching.proto
COPY shared/proto/job_service.proto ./proto/job_service.proto
RUN MATCHING_DB_PASSWORD=build-only npm exec prisma generate
RUN npm run build

FROM node:24-alpine
ENV NODE_ENV=production
WORKDIR /app
COPY services/ai-matching-service/package.json services/ai-matching-service/package-lock.json ./
RUN npm ci --omit=dev
COPY --from=build /app/dist ./dist
COPY --from=build /app/proto ./proto
USER node
EXPOSE 3006
CMD ["node", "dist/main.js"]

