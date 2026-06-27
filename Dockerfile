FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app
COPY mvnw .
COPY .mvn .mvn
COPY pom.xml .
RUN ./mvnw dependency:go-offline -q
COPY src src
RUN ./mvnw package -DskipTests -q

FROM eclipse-temurin:21-jre-alpine AS runtime
LABEL maintainer="Enterprise Banking Platform"
LABEL version="1.0.0"

RUN addgroup -S banking && adduser -S banking -G banking

WORKDIR /app
RUN mkdir -p /app/logs && chown -R banking:banking /app

COPY --from=builder --chown=banking:banking /app/target/*.jar app.jar

RUN keytool -genkeypair \
    -alias banking-ssl \
    -keyalg RSA \
    -keysize 4096 \
    -storetype PKCS12 \
    -keystore /app/keystore.p12 \
    -validity 3650 \
    -storepass changeit \
    -dname "CN=Enterprise Banking,OU=IT,O=Enterprise,L=London,ST=England,C=GB" \
    2>/dev/null || true

COPY --chown=banking:banking src/main/resources/keystore.p12 /app/keystore.p12 2>/dev/null || true

USER banking

EXPOSE 8443

ENV JAVA_OPTS="\
  -server \
  -XX:+UseG1GC \
  -XX:MaxGCPauseMillis=200 \
  -XX:+UseStringDeduplication \
  -XX:+HeapDumpOnOutOfMemoryError \
  -XX:HeapDumpPath=/app/logs/heapdump.hprof \
  -Djava.security.egd=file:/dev/./urandom \
  -Dfile.encoding=UTF-8 \
  -Dspring.config.location=classpath:/application.yml"

HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
  CMD wget -q --spider --no-check-certificate https://localhost:8443/actuator/health || exit 1

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
