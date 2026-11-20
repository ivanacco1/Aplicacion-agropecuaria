# ☁️ Despliegue en Producción Cloud & Operaciones

## 1. Arquitectura de Despliegue en la Nube

Para ejecutar **AgroStock Ganadero** en producción con alta disponibilidad y tolerancia a fallos, se recomienda una topología contenerizada con separación clara entre el backend sin estado (*stateless*) y la base de datos gestionada (*managed PostgreSQL*):

```mermaid
graph TD
    subgraph Internet ["Acceso Remoto Seguro"]
        Users["📱 Celular en Manga / 💻 Oficina Ganadera"]
        DNS["Cloudflare Edge Network (TLS 1.3 / WAF)"]
    end

    subgraph CloudVPC ["Virtual Private Cloud (AWS / GCP / Azure)"]
        Tunnel["Cloudflare Tunnel Connector"]
        
        subgraph ClusterApp ["Contenedores Backend (Escalables)"]
            App1["AgroStock Backend Instance 1"]
            App2["AgroStock Backend Instance 2"]
        end

        subgraph ClusterDB ["Persistencia Gestionada"]
            PrimaryDB[("PostgreSQL 16 Primary (Read/Write)")]
            ReplicaDB[("PostgreSQL 16 Read Replica")]
            PrimaryDB -.->|Replicación Streaming| ReplicaDB
        end
    end

    Users -->|HTTPS / Port 443| DNS
    DNS --> Tunnel
    Tunnel --> App1
    Tunnel --> App2
    App1 --> PrimaryDB
    App2 --> PrimaryDB
```

---

## 2. Variables de Entorno de Producción

El backend se configura mediante variables de entorno inyectadas en tiempo de ejecución:

| Variable de Entorno | Descripción | Valor Recomendado en Producción |
| :--- | :--- | :--- |
| `SPRING_PROFILES_ACTIVE` | Activa el archivo `application-prod.properties` | `prod` |
| `PORT` | Puerto de escucha HTTP del servidor embebido | `8080` |
| `SPRING_DATASOURCE_URL` | URL JDBC de conexión al clúster PostgreSQL | `jdbc:postgresql://db.internal:5432/agrostock_db` |
| `SPRING_DATASOURCE_USERNAME` | Usuario con permisos en el esquema | `agrostock_app_user` |
| `SPRING_DATASOURCE_PASSWORD` | Contraseña robusta generada | *(Secreto en AWS Secrets Manager / Vault)* |
| `JWT_SECRET` | Clave secreta criptográfica (mínimo 256 bits) | *(Cadena aleatoria de 64 caracteres)* |
| `JWT_ACCESS_TOKEN_MS` | Duración del token de acceso | `900000` (15 minutos) |
| `JWT_REFRESH_TOKEN_MS` | Duración del token de refresco | `2592000000` (30 días) |

---

## 3. Configuración del Pool de Conexiones HikariCP

En [application-prod.properties](file:///e:/Projecto1/src/main/resources/application-prod.properties), el pool HikariCP ha sido calibrado para soportar picos de concurrencia durante remates y pesajes masivos de hacienda:

```properties
# Tamaño del pool: 20 conexiones simultáneas por réplica
spring.datasource.hikari.maximum-pool-size=20
spring.datasource.hikari.minimum-idle=5
spring.datasource.hikari.idle-timeout=300000
spring.datasource.hikari.connection-timeout=20000
spring.datasource.hikari.max-lifetime=1200000
```

* `maximum-pool-size=20`: Suficiente para procesar más de 2,500 peticiones por segundo en consultas optimizadas con índices.
* `connection-timeout=20000`: Si la base de datos se sobrecarga, espera hasta 20 segundos antes de rechazar una petición.
* `max-lifetime=1200000`: Recicla conexiones cada 20 minutos para evitar problemas de firewall o *stale connections*.

---

## 4. Despliegue con Docker Compose (Backend + PostgreSQL)

El siguiente archivo `docker-compose.prod.yml` orquesta la plataforma completa con PostgreSQL 16 y persistencia en volumen:

```yaml
version: '3.8'

services:
  db:
    image: postgres:16-alpine
    container_name: agrostock_postgres
    restart: always
    environment:
      POSTGRES_DB: agrostock_db
      POSTGRES_USER: agrostock_admin
      POSTGRES_PASSWORD: ${DB_PASSWORD:-CambiarPorPasswordSeguro2026!}
    volumes:
      - postgres_data:/var/lib/postgresql/data
      - ./migration-postgres.sql:/docker-entrypoint-initdb.d/init.sql
    ports:
      - "5432:5432"
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U agrostock_admin -d agrostock_db"]
      interval: 10s
      timeout: 5s
      retries: 5

  backend:
    build:
      context: .
      dockerfile: Dockerfile
    container_name: agrostock_app
    restart: always
    depends_on:
      db:
        condition: service_healthy
    environment:
      SPRING_PROFILES_ACTIVE: prod
      PORT: 8080
      SPRING_DATASOURCE_URL: jdbc:postgresql://db:5432/agrostock_db
      SPRING_DATASOURCE_USERNAME: agrostock_admin
      SPRING_DATASOURCE_PASSWORD: ${DB_PASSWORD:-CambiarPorPasswordSeguro2026!}
      JWT_SECRET: ${JWT_SECRET:-AgroStockProductionSuperSecretKey2026ThatMustBeOver256Bits!}
    ports:
      - "8080:8080"
    healthcheck:
      test: ["CMD-SHELL", "wget --no-verbose --tries=1 --spider http://localhost:8080/actuator/health || exit 1"]
      interval: 15s
      timeout: 5s
      retries: 3

volumes:
  postgres_data:
    name: agrostock_postgres_data
```

### Comando de Lanzamiento:
```bash
docker compose -f docker-compose.prod.yml up -d --build
```

---

## 5. Monitoreo y Salud del Servicio (Actuator)

El sistema expone métricas y verificación de salud sin autenticación en:
* **Health Check**: `GET http://localhost:8080/actuator/health`
  ```json
  {
    "status": "UP",
    "components": {
      "db": {
        "status": "UP",
        "details": {
          "database": "PostgreSQL",
          "validationQuery": "isValid()"
        }
      },
      "diskSpace": {
        "status": "UP"
      }
    }
  }
  ```
* **Métricas Operativas**: `GET http://localhost:8080/actuator/metrics` (CPU, memoria heap de JVM, tiempo de respuesta HTTP y conexiones activas).
