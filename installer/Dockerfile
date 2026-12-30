FROM --platform=${BUILDPLATFORM} node:22-slim AS frontend

WORKDIR /frontend
COPY frontend /frontend
# Web 类型检查在 2 GB 堆上限下会耗尽内存。镜像由 Spring Boot 动态压缩，跳过生成 gzip 副本。
RUN npm install -g pnpm@10.4.1 && \
    pnpm install && \
    NODE_OPTIONS=--max-old-space-size=4096 CORDYS_SKIP_GZIP=true pnpm run build


FROM node:26.13.1-alpine AS cockpit-runtime


FROM eclipse-temurin:21-jdk AS build
WORKDIR /build
COPY . /build
COPY --from=frontend /frontend/packages/web/dist /build/frontend/packages/web/dist
COPY --from=frontend /frontend/packages/mobile/dist /build/frontend/packages/mobile/dist

RUN ./mvnw clean package -DskipTests -pl '!frontend' && \
    mkdir backend/app/target/dependency && \
    cd backend/app/target/dependency && \
    jar -xf ../*.jar

FROM ghcr.io/cordys-dev/cordys-base:latest

LABEL maintainer="FIT2CLOUD <support@fit2cloud.com>"

ARG MODULE=app
ARG DEPENDENCY=/build/backend/${MODULE}/target/dependency

COPY --from=build ${DEPENDENCY}/BOOT-INF/lib /app/lib
COPY --from=build ${DEPENDENCY}/META-INF /app/META-INF
# META-INF 中的文件系统 SPI 需要对应的 Spring Boot Loader 类。
COPY --from=build ${DEPENDENCY}/org /app/org
COPY --from=build ${DEPENDENCY}/BOOT-INF/classes /app
COPY --from=build /build/backend/${MODULE}/src/main/resources/static /app/static
COPY installer/shells /shells
COPY installer/conf /installer/conf

COPY installer/mcp /app/mcp
COPY --from=cockpit-runtime /usr/local/bin/node /usr/local/bin/node
COPY installer/cockpit/bundle /app/cockpit/bundle
COPY installer/cockpit/skills /app/cockpit/skills
RUN apk add --no-cache libstdc++ && node --version

ENV JAVA_CLASSPATH=/app:/app/lib/*
ENV JAVA_MAIN_CLASS=cn.cordys.Application
ENV AB_OFF=true
ENV JAVA_OPTIONS="-Dfile.encoding=utf-8 -Djava.awt.headless=true --add-opens java.base/jdk.internal.loader=ALL-UNNAMED --add-opens java.base/java.util=ALL-UNNAMED"

ARG CRM_VERSION=main
ENV CRM_VERSION=${CRM_VERSION}

RUN echo "CRM_VERSION value during build: ${CRM_VERSION}"
RUN echo -n "${CRM_VERSION}" > /tmp/CRM_VERSION

VOLUME [ "/opt/cordys" ]

EXPOSE 8081 8082 8088 3306

RUN chmod 777  /shells/*.sh
ENTRYPOINT ["sh", "/shells/start-all.sh"]
