# 🐂 AgroStock Ganadero — Plataforma AgTech & ERP Operativo Offline-First

[![Java](https://img.shields.io/badge/Java-21%20%2F%2025-orange.svg?logo=openjdk)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.2-brightgreen.svg?logo=springboot)](https://spring.io/projects/spring-boot)
[![Spring Security](https://img.shields.io/badge/Spring%20Security-6.4-green.svg?logo=springsecurity)](https://spring.io/projects/spring-security)
[![SQLite](https://img.shields.io/badge/SQLite-WAL%20Local--First-lightgrey.svg?logo=sqlite)](https://www.sqlite.org/)
[![PWA](https://img.shields.io/badge/PWA-Offline--First%20IndexedDB-purple.svg)]()
[![PostgreSQL](https://img.shields.io/badge/Cloud%20Roadmap-PostgreSQL%20RLS-blue.svg?logo=postgresql)](migration-postgres.sql)
[![Docker](https://img.shields.io/badge/Docker-Ready-2496ED.svg?logo=docker)](Dockerfile)

> **Plataforma integral de gestión ganadera de precisión, diseñada con arquitectura Local-First / Offline-First para entornos rurales, control de acceso RBAC con JWT y motor agronómico/económico en tiempo real.**

AgroStock Ganadero transforma el registro de campo tradicional en un **sistema inteligente de decisiones**: proyecta fechas de faena según Ganancia Diaria de Peso (GDP) y demanda de materia seca, optimiza la rotación de potreros por Equivalente Vaca (`EV/ha`), bloquea automáticamente despachos a frigorífico con carencia farmacológica activa (SENASA) sugiriendo sustitutos limpios, y calcula el margen neto real con desbaste comercial.

---

## ✨ Diferenciales Técnicos y de Dominio

1. **Bloqueo Sanitario SENASA (`HTTP 422`) + Sustitutos Inteligentes:** Al emitir una Guía de Tránsito (DT-e) con destino a faena/frigorífico, `DispatchService` verifica los períodos de carencia farmacológica activos. Si el lote está en carencia, bloquea la operación y `IntelligenceService` sugiere animales limpios de la misma categoría.
2. **Motor Agronómico y Económico:**
   - Cálculo de carga animal en **Equivalente Vaca (`1 EV = 400 kg`)** e ingesta de Materia Seca (`2.8% PV`).
   - Recomendador de rotación forrajera cruzando días de ocupación vs. descanso de potreros.
   - Calculadora gestacional de **283 días** con hitos de tacto y secado.
   - Valuación de hacienda conectada a precios de referencia (Cañuelas/Liniers) con **desbaste comercial configurable (5–8%)**.
3. **PWA Offline-First (Outbox Pattern en IndexedDB):** Diseñada para trabajar en la manga sin señal 3G/4G. El **Modo Manga Táctil** y el **Modo Solar** de alto contraste encolan mutaciones en IndexedDB con `X-Idempotency-Key` y sincronizan automáticamente al recuperar conectividad mediante Service Worker.
4. **Seguridad Stateless JWT + RBAC Zero-Trust:**
   - Access Tokens de corta vida (15 min) y Refresh Tokens rotativos en cookie `HttpOnly` persistidos por hash SHA-256 en `refresh_tokens` con revocación en `/api/auth/logout`.
   - Política *deny-by-default* para mutaciones en `SecurityConfig` y `LoginRateLimiter` anti-fuerza bruta.

---

## 🏗️ Arquitectura

- **Backend:** Java 21 / 25 + Spring Boot 3.4.2 + Spring Security 6.4 + `JdbcClient` (SQL explícito parametrizado para consultas analíticas).
- **Frontend:** SPA/PWA en Vanilla JS modular (ES6+), Tailwind CSS, Chart.js y Lucide Icons, sin pasos de build complejos.
- **Persistencia Activa (Edge / Local-First):** SQLite 3.48 en modo **WAL** (`PRAGMA journal_mode = WAL; PRAGMA foreign_keys = ON;`). Si clonas el repositorio desde cero sin base de datos, `DatabaseConfig` crea automáticamente las 13 tablas del sistema y siembra datos realistas de demostración.
- **Diseño Cloud Multi-Tenant (Fase 2):** El script [`migration-postgres.sql`](migration-postgres.sql) y la arquitectura documentada en [`docs/`](docs/README.md) definen el modelo de migración a PostgreSQL con discriminador `tenant_id UUID` y Row Level Security (`RLS`).

---

## 👥 Matriz RBAC & Credenciales de Demo (Quick Login)

La interfaz incluye un selector rápido de demostración (`password123` para todos los usuarios sembrados):

| Rol | Usuario Demo | Permisos Principales |
| :--- | :--- | :--- |
| **`OWNER`** | `owner@agrostock.com` | Acceso total: Finanzas, Economía, Usuarios, Backup y Operaciones. |
| **`VET`** | `vet@agrostock.com` | Sanidad, Farmacia/Insumos, Guías de Despacho (`POST`/`PUT`) y lectura de Hacienda. |
| **`FOREMAN`** | `capataz@agrostock.com` | Operaciones de campo: Modo Manga, Croquis 2D, Lotes, Potreros y Caravanas. |
| **`VIEWER`** | `inversor@agrostock.com` | Solo lectura (Dashboard, Gráficos, Hacienda, Caravanas, Historial). |

---

## 🚀 Instalación y Ejecución

### Opción 1: Ejecución Local (Maven / Java 21+)
```bash
# 1. Ejecutar suite completa de tests unitarios y de integración
mvn clean test

# 2. Compilar y ejecutar el servidor en http://localhost:8000
mvn clean package -DskipTests
java -jar target/agrostock-backend-1.0.0.jar --server.port=8000
```
*(En Windows también dispones de `compile_java.bat`, `run_java.bat` y `test_java.bat`.)*

### Opción 2: Docker & Docker Compose
```bash
docker compose up --build
```
La aplicación estará disponible en `http://localhost:8000` con persistencia de SQLite en el volumen `agrostock_data` y healthcheck en `/actuator/health`.

---

## 📚 Documentación Técnica Detallada

- [Índice General de Documentación](docs/README.md)
- [01. Arquitectura SaaS Multi-Tenant (Diseño Cloud)](docs/01-arquitectura-saas-multitenant.md)
- [02. Autenticación JWT & Seguridad](docs/02-autenticacion-jwt-seguridad.md)
- [03. Control de Acceso Basado en Roles (RBAC)](docs/03-control-acceso-rbac.md)
- [04. Migración a PostgreSQL](docs/04-migracion-postgresql-database.md)
- [05. Despliegue en Producción Cloud](docs/05-despliegue-produccion-cloud.md)
- [06. Suite de Testing & Auditoría](docs/06-suite-testing-auditoria.md)
