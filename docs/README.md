# 📚 Suite de Documentación Técnica — AgroStock Ganadero SaaS

Bienvenido al centro de documentación técnica y arquitectónica de **AgroStock Ganadero**. Aquí encontrará las especificaciones detalladas organizadas por áreas de especialidad técnica:

---

## 🗂️ Índice de Documentación por Tema

```
docs/
├── 01-arquitectura-saas-multitenant.md   # Aislamiento B2B, Column Discriminator & RLS
├── 02-autenticacion-jwt-seguridad.md     # Access Tokens, Refresh Cookies & Flujos Auth
├── 03-control-acceso-rbac.md             # Matriz de 4 Roles (OWNER, VET, FOREMAN, VIEWER)
├── 04-migracion-postgresql-database.md   # Script DDL, ETL SQLite a Postgres & Tests RLS
├── 05-despliegue-produccion-cloud.md     # Docker Compose, HikariCP, Variables de Entorno & Actuator
└── 06-suite-testing-auditoria.md         # Suite de 77 Tests, MockMvc, SQLite In-Memory & QA
```

---

## 📖 Resumen de Módulos Documentados

### 1. [01. Arquitectura SaaS Multi-Tenant & Aislamiento de Datos](file:///e:/Projecto1/docs/01-arquitectura-saas-multitenant.md)
* Modelo B2B multi-empresa con inquilinos independientes.
* Análisis comparativo entre bases de datos dedicadas, esquemas separados y **Discriminador por Columna (`tenant_id UUID`)**.
* Implementación de **PostgreSQL Row Level Security (RLS)** obligatorio con `FORCE ROW LEVEL SECURITY`.
* Integración en Spring Boot con `TenantContext` (`ThreadLocal`), `TenantFilter` y enlace dinámico de sesión con `SET LOCAL app.current_tenant_id`.

### 2. [02. Autenticación JWT & Seguridad Empresarial](file:///e:/Projecto1/docs/02-autenticacion-jwt-seguridad.md)
* Estrategia de tokens duales: **Access Token** de corta duración (15 minutos) + **Refresh Token** de larga duración (30 días).
* Almacenamiento seguro del refresh token en **Cookie HTTP** con banderas `HttpOnly`, `Secure` y `SameSite=Lax`.
* Especificación completa de los contratos de la API en `/api/auth` (`/login`, `/refresh`, `/logout`, `/register-establishment`, `/me`).
* Carga útil (*claims*) de tokens con firma criptográfica HMAC-SHA256 (JJWT 0.12.6).

### 3. [03. Control de Acceso Basado en Roles (RBAC)](file:///e:/Projecto1/docs/03-control-acceso-rbac.md)
* Definición de las 4 figuras operativas del campo:
  * **OWNER (Dueño)**: Acceso total, balances financieros, márgenes de lotes, precios de mercado y copias de seguridad.
  * **VET (Veterinario)**: Sanidad, fármacos, tiempos de retiro SENASA y emisión de guías de despacho DTe.
  * **FOREMAN (Capataz)**: Modo Manga táctil, pesadas de hacienda, nacimientos, mortandades y traslados.
  * **VIEWER (Inversor)**: Solo lectura de inventario, croquis 2D y proyecciones de faena.
* Matriz exhaustiva de endpoints HTTP vs Roles autorizados.

### 4. [04. Migración a PostgreSQL & Gestión de Base de Datos](file:///e:/Projecto1/docs/04-migracion-postgresql-database.md)
* Especificación técnica del script maestro [migration-postgres.sql](file:///e:/Projecto1/migration-postgres.sql).
* Guía de extracción, transformación y carga (ETL) para trasladar datos desde `ganaderia.db` (SQLite) a PostgreSQL.
* Restricciones de unicidad compuestas por inquilino (`(tenant_id, tag_number)`).
* Script de auditoría con casos de prueba para validar que no existan fugas de datos entre clientes.

### 5. [05. Despliegue en Producción Cloud & Operaciones](file:///e:/Projecto1/docs/05-despliegue-produccion-cloud.md)
* Guía de infraestructura contenerizada con Docker y Docker Compose para backend y PostgreSQL.
* Ajuste del pool de conexiones `HikariCP` para alta concurrencia.
* Configuración de variables de entorno y perfiles de Spring (`prod` vs `dev`).
* Monitoreo de salud y telemetría mediante Spring Boot Actuator (`/actuator/health`).

### 6. [06. Suite de Testing Automatizada & Auditoría de Calidad](file:///e:/Projecto1/docs/06-suite-testing-auditoria.md)
* Cobertura de **77 pruebas automatizadas (100% pasando)** en backend, API REST y seguridad.
* Pruebas de integración sobre controladores REST con `MockMvc` (contratos HTTP, validación DTO y cabeceras).
* Verificación matemática de modelos ganaderos (GDP, SENASA carencias, rotación de pastoreo EV/ha) con SQLite en memoria.
* Auditoría de seguridad: Aislamiento ThreadLocal multi-tenant y matriz de permisos para los 4 roles RBAC.
