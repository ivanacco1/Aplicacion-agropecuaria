# ========================================================
# Dockerfile Multi-Stage para AgroStock Ganadero
# ========================================================

# Etapa 1: Build
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /build

RUN apk add --no-cache maven

COPY pom.xml .
COPY src ./src
COPY static ./static

# Compilar JAR optimizado (los tests se ejecutan en el pipeline CI)
RUN mvn clean package -DskipTests

# Etapa 2: Runtime Ligero y Seguro
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Crear usuario de sistema sin privilegios root
RUN addgroup -S agrostock && adduser -S agrostock -G agrostock

# Crear directorio persistente para SQLite
RUN mkdir -p /app/data && chown -R agrostock:agrostock /app

COPY --from=builder --chown=agrostock:agrostock /build/target/agrostock-backend-1.0.0.jar app.jar
COPY --from=builder --chown=agrostock:agrostock /build/static ./static

USER agrostock

ENV PORT=8000
ENV SPRING_PROFILES_ACTIVE=prod
ENV SPRING_DATASOURCE_URL=jdbc:sqlite:/app/data/ganaderia.db
ENV SPRING_DATASOURCE_DRIVER=org.sqlite.JDBC

EXPOSE 8000

# Health check nativo consultando Spring Actuator
HEALTHCHECK --interval=30s --timeout=5s --start-period=25s --retries=3 \
  CMD wget --no-verbose --tries=1 --spider http://localhost:8000/actuator/health || exit 1

# Optimización de JVM en contenedores (G1GC + memoria adaptativa)
ENTRYPOINT ["java", "-XX:+UseG1GC", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
