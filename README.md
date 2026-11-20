# 🐂 AgroStock Ganadero — AgTech SaaS & ERP Operativo

[![Java](https://img.shields.io/badge/Java-21%20%2F%2025-orange.svg?logo=openjdk)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.2-brightgreen.svg?logo=springboot)](https://spring.io/projects/spring-boot)
[![Spring Security](https://img.shields.io/badge/Spring%20Security-6.4-green.svg?logo=springsecurity)](https://spring.io/projects/spring-security)
[![Multi-Tenant](https://img.shields.io/badge/Multi--Tenant-SaaS%20B2B-purple.svg)]()
[![Database](https://img.shields.io/badge/PostgreSQL-16%20RLS-blue.svg?logo=postgresql)](https://www.postgresql.org/)
[![SQLite](https://img.shields.io/badge/SQLite-Local%20WAL-lightgrey.svg?logo=sqlite)](https://www.sqlite.org/)
[![Testing](https://img.shields.io/badge/Tests-83%20Passing-success.svg?logo=junit5)](https://junit.org/)
[![Docker](https://img.shields.io/badge/Docker-Ready-2496ED.svg?logo=docker)](https://www.docker.com/)
[![License](https://img.shields.io/badge/License-Proprietary-red.svg)]()

> **Plataforma integral de gestión ganadera de precisión, arquitectura SaaS Multi-Tenant (B2B), soporte a la decisión agronómica y valuación económica en tiempo real.**  
> Diseñada para transformar el registro de campo tradicional en un **sistema inteligente de operaciones**, optimizando pastoreo rotativo, trazabilidad individual (RFID/caravanas), alerta preventiva de carencias farmacológicas (SENASA) y rentabilidad por kilo producido con aislamiento riguroso entre estancias mediante **PostgreSQL Row Level Security (RLS)**.

---

## 📚 Documentación Técnica por Módulos

Para consultar las especificaciones técnicas completas organizadas por área temática:

* 🏢 **[01. Arquitectura SaaS Multi-Tenant & Aislamiento de Datos](docs/01-arquitectura-saas-multitenant.md)**: Modelo B2B, estrategia de Discriminador por Columna (`tenant_id UUID`), políticas de RLS nativas en PostgreSQL y gestión de contexto de hilos (`TenantContext`).
* 🔐 **[02. Autenticación JWT, Rate Limiting & Seguridad](docs/02-autenticacion-jwt-seguridad.md)**: Tokens duales, mitigación anti-fuerza bruta (`LoginRateLimiter`), cabeceras HTTP de defensa en profundidad, CRUD de equipo y aislamiento de sesiones.
* 👥 **[03. Control de Acceso Basado en Roles (RBAC)](docs/03-control-acceso-rbac.md)**: Matriz estricta de permisos para los 4 roles (`OWNER`, `VET`, `FOREMAN`, `VIEWER`), gestión de usuarios y segregación de funciones.
* 🐘 **[04. Migración a PostgreSQL & Base de Datos](docs/04-migracion-postgresql-database.md)**: Guía ETL desde SQLite `ganaderia.db` a PostgreSQL, script [migration-postgres.sql](migration-postgres.sql) y auditoría de RLS.
* ☁️ **[05. Despliegue en Producción Cloud & Operaciones](docs/05-despliegue-produccion-cloud.md)**: Docker Compose para producción con PostgreSQL, ajuste del pool HikariCP, variables de entorno y telemetría Actuator.
* 🧪 **[06. Suite de Testing Automatizada & Auditoría de Calidad](docs/06-suite-testing-auditoria.md)**: Reporte técnico de 83 pruebas automatizadas en MockMvc, SQLite en memoria, rate limiting y seguridad RBAC/RLS.

---

## 📑 Tabla de Contenidos

1. [Visión General & Propuesta de Valor](#-visión-general--propuesta-de-valor)
2. [Arquitectura Tecnológica & Multi-Tenancy](#-arquitectura-tecnológica--multi-tenancy)
3. [Seguridad & Control de Acceso (RBAC)](#-seguridad--control-de-acceso-rbac)
4. [Módulos del Sistema](#-módulos-del-sistema)
   - [4.1 Control & Dashboard Principal](#41-control--dashboard-principal)
   - [4.2 Modo Manga Táctil (Conteo Rápido de Campo)](#42-modo-manga-táctil-conteo-rápido-de-campo)
   - [4.3 Croquis 2D & Esquema de Potreros](#43-croquis-2d--esquema-de-potreros)
   - [4.4 Trazabilidad Individual & Caravanas (RFID)](#44-trazabilidad-individual--caravanas-rfid)
   - [4.5 Sanidad, Farmacia & Carencia SENASA](#45-sanidad-farmacia--carencia-senasa)
   - [4.6 Motor de Decisión & IA Ganadera (Módulo A)](#46-motor-de-decisión--ia-ganadera-módulo-a)
   - [4.7 Gestión Económica & Margen Bruto (Módulo C)](#47-gestión-económica--margen-bruto-módulo-c)
5. [Modelos Agronómicos & Algoritmos](#-modelos-agronómicos--algoritmos)
6. [Referencia de API REST](#-referencia-de-api-rest)
7. [Modelo de Base de Datos & RLS](#-modelo-de-base-de-datos--rls)
8. [Instalación y Ejecución Local](#-instalación-y-ejecución-local)
9. [Entorno de Producción y Docker](#-entorno-de-producción-y-docker)
10. [Suite de Testing Automatizada](#-suite-de-testing-automatizada)
11. [Pipeline CI/CD](#-pipeline-cicd)

---

## 🌟 Visión General & Propuesta de Valor

La mayoría de las herramientas de campo actúan como simples *"visores de base de datos"* o planillas Excel con botones: solo muestran tablas estáticas. **AgroStock Ganadero** rompe con ese paradigma integrando **inteligencia operativa y modelos matemáticos**:

* **De registrar pesajes a proyectar faenas**: No solo guarda el peso; calcula la Ganancia Diaria de Peso (GDP) individual, proyecta la fecha exacta en que el animal alcanzará los 420 kg y calcula cuánto pasto/materia seca demandará.
* **De ver potreros a optimizar pastoreos**: Un algoritmo cruza los días de permanencia y carga EV/ha con los días de descanso y rebrote forrajero para recomendar qué tropa mover y adónde.
* **De contar animales a valuar el negocio**: Conecta el stock con las pizarras del Mercado Agroganadero (Cañuelas / Liniers) para calcular el patrimonio vivo, margen bruto y el **Costo del Kilo Ganado ($/kg)**.
* **Blindaje Sanitario Oficial**: Validación automática de períodos de carencia para evitar despachos a faena con residuos farmacológicos activos.

---

## 🏗️ Arquitectura Tecnológica

El sistema utiliza una arquitectura desacoplada monolítica-modular optimizada para alta velocidad y bajo consumo de recursos:

```mermaid
graph TD
    subgraph Cliente ["Cliente / Dispositivos de Campo"]
        UI["SPA / PWA Responsive"]
        Offline["Service Worker & Cache Storage"]
        Bluetooth["Web Bluetooth / RFID Reader"]
        UI --> Offline
        UI --> Bluetooth
    end

    subgraph Backend ["Servidor Spring Boot 3.4 (Java 21/25)"]
        Tomcat["Tomcat Embebido (:8000)"]
        Controllers["Controladores REST (/api/*)"]
        Actuator["Spring Actuator (/actuator/health)"]
        
        subgraph Servicios ["Capa de Servicios de Negocio"]
            IntelServ["IntelligenceService (IA & Pastoreo)"]
            EconServ["EconomicsService (Valuación & Margen)"]
            AnimServ["AnimalService (Caravanas & GDP)"]
            DispServ["DispatchService (Guías & Carencia)"]
            LiveServ["LivestockService (Lotes & Potreros)"]
            HealthServ["HealthService & SupplyService"]
        end
        
        JdbcClient["Spring JdbcClient (Consultas SQL Seguras)"]
        Hikari["HikariCP Pool"]
    end

    subgraph Persistencia ["Almacenamiento Local / Cloud"]
        SQLite[("ganaderia.db (SQLite WAL Mode)")]
        DataDir["/app/data (Volumen Persistente Docker)"]
        Cloudflare["Cloudflare Tunnel (Acceso Seguro HTTPS)"]
    end

    UI -->|HTTP / JSON| Tomcat
    Tomcat --> Controllers
    Tomcat --> Actuator
    Controllers --> Servicios
    Servicios --> JdbcClient
    JdbcClient --> Hikari
    Hikari --> SQLite
    SQLite --- DataDir
    Cloudflare -.->|Túnel Seguro| Tomcat
```

### Componentes Tecnológicos Clave
* **Backend**: Java 21/25 LTS con **Spring Boot 3.4.2**.
* **Acceso a Datos**: `JdbcClient` de Spring para consultas SQL parametrizadas, de alto rendimiento y libres de sobrecarga ORM.
* **Base de Datos**: **SQLite 3.48** configurado con:
  * `PRAGMA journal_mode = WAL;` (Write-Ahead Logging para lectura/escritura concurrentes sin bloqueo).
  * `PRAGMA foreign_keys = ON;` (Integridad referencial estricta).
* **Frontend**: Vanilla JavaScript modular (ES6+), **Tailwind CSS 3**, **Lucide Icons** y **Chart.js**.
* **Contenedores**: Docker Multi-stage build con imagen runtime `eclipse-temurin:21-jre-alpine`.
* **Testing**: JUnit 5, Mockito, MockMvc, AssertJ con compatibilidad comprobada en Java 25.

---

## 📦 Módulos del Sistema

### 3.1 Control & Dashboard Principal
* **Panel de KPIs en Vivo**: Total de cabezas, cantidad de potreros y hectáreas activas, Carga general (EV/ha), Ganancia Diaria de Peso promedio (+0.51 kg/d) y alertas de insumos críticos.
* **Tarjeta de Inteligencia & Faena**: Visualiza en tiempo real cuántas cabezas están listas para remate inmediato y desvíos de peso detectados.
* **Tarjeta de Valuación Patrimonial**: Valor monetario total del ganado en pie en base a cotizaciones actualizadas y costo estimado por kilo producido.
* **Semáforo de Carencia Sanitaria**: Bloque visual de alerta crítica que advierte si existen tropas bajo tratamiento veterinario activo.

### 3.2 Modo Manga Táctil (Conteo Rápido de Campo)
* Interfaz con botones táctiles de gran tamaño para operar con una sola mano desde un teléfono o tablet en la manga/corral.
* Registro ultra rápido con un toque:
  * Nacimientos (+1 con registro automático en lote).
  * Muertes (-1 con selector de causa: enfermedad, timpanismo, accidente, etc.).
  * Pesadas de control con teclado numérico integrado y confirmación sonora.
  * Traslados de potrero inmediatos.

### 3.3 Croquis 2D & Esquema de Potreros
* Representación gráfica del plano del campo con distribución en grilla.
* Semáforo agronómico por potrero:
  * 🟢 **Verde (Óptimo)**: Carga entre 0.40 y 1.25 EV/ha y menos de 7 días de permanencia.
  * 🟡 **Amarillo (Atención)**: Entre 8 y 14 días de pastoreo. Planificar rotación.
  * 🔴 **Rojo (Sobrepastoreo Crítico)**: Más de 14 días o carga > 1.25 EV/ha.
  * 🌱 **Verde Claro (Descanso / Recuperado)**: Potreros sin hacienda con conteo de días de descanso acumulados.

### 3.4 Trazabilidad Individual & Caravanas (RFID)
* Registro unitario por caravana visual y chip RFID (norma ISO 11784/11785).
* Ficha individual con historial de pesajes y curva histórica de Ganancia Diaria de Peso.
* **Módulo Reproductivo**:
  * Fecha de inseminación/servicio.
  * Cálculo automático de gestación (283 días promedio bovino).
  * Hitos automáticos: Alerta de tacto rectal (día 45 a 60) y secado de ubre (día 223 / pre-parto).

### 3.5 Sanidad, Farmacia & Carencia SENASA
* Registro de eventos sanitarios vinculados al catálogo de insumos.
* Cada medicamento posee definido su **período de retiro / carencia en días**.
* **Bloqueo Inteligente de Despacho**: Si una tropa recibió medicación, el sistema calcula la fecha de liberación y prohíbe el despacho a faena hasta cumplido el plazo legal.
* Generador de **Guías de Despacho (DTA / DTE)** con advertencia sanitaria incorporada.

### 3.6 Motor de Decisión & IA Ganadera (Módulo A)
* **Proyector de Faena**:
  $$\text{Días a Faena} = \left\lceil \frac{\text{Peso Objetivo (420 kg)} - \text{Peso Actual}}{\text{GDP Real (kg/día)}} \right\rceil$$
* **Consumo de Materia Seca**:
  $$\text{Consumo Diario (kg MS)} = \text{Peso Vivo (kg)} \times 0.028$$
* **Detector de Anomalías Clínicas**:
  * Alerta instantánea ante $\text{GDP} < 0$ (pérdida de peso entre pesajes) indicando urgencia veterinaria.
  * Alerta ante $\text{GDP} < 0.20 \text{ kg/día}$ (estancamiento nutricional).
* **Recomendador de Pastoreo Rotativo**:
  * Empareja potreros ocupados en estado crítico con los potreros en descanso que poseen el mayor score de rebrote forrajero ($\ge 25\text{ días}$).

### 3.7 Gestión Económica & Margen Bruto (Módulo C)
* **Valuación en Pie**:
  $$\text{Valuación Lote (\$)} = \text{Cabezas} \times \text{Peso Promedio (kg)} \times \text{Precio Mercado (\$/kg)}$$
* **Pizarra Editable en Vivo**: Interfaz para actualizar los valores del Mercado Agroganadero (Cañuelas / Liniers) por categoría (*Novillo, Novillito, Ternero, Vaquillona, Vaca de Cría, Toro*).
* **Costo del Kilo Ganado (\$/kg producido)**:
  $$\text{Costo por kg} = \frac{\text{Costos Sanitarios Reales} + \text{Costos Operativos/Alimentación}}{\text{Kilos Producidos en el Período}}$$
* **Margen Bruto Proyectado**: Desglose de ingresos brutos menos costos directos sanitarios, de compra y operativos lote por lote.

---

## 🌾 Modelos Agronómicos & Algoritmos

| Concepto Agronómico | Definición / Fórmula Implementada | Valor Referencial en el Sistema |
| :--- | :--- | :--- |
| **Equivalente Vaca (EV)** | Requerimiento de una vaca de 400 kg gestando y criando un ternero. | $1\text{ EV} = 400\text{ kg de peso vivo}$ |
| **Carga Animal (EV/ha)** | $\text{EV/ha} = \frac{\sum (\text{Kilos Totales} / 400)}{\text{Superficie (ha)}}$ | Óptimo: $0.40 - 1.25\text{ EV/ha}$ |
| **Regla de Rotación** | Límite máximo de permanencia para evitar degradación radicular. | Máximo $14\text{ días}$ por parcela |
| **Descanso Forrajero** | Período necesario para que la pastura alcance su pico de proteína. | Óptimo: $25 - 45\text{ días}$ |
| **Consumo Diario (MS)** | Ingesta voluntaria estimada de materia seca en bovinos en pastoreo. | $2.8\% \text{ a } 3.0\%$ del peso vivo |
| **Gestación Bovina** | Duración estándar del ciclo reproductivo. | $283\text{ días}$ |

---

## 📡 Referencia de API REST

### Módulo de Inteligencia & Decisión (`/api/intelligence`)

| Método | Endpoint | Descripción | Respuesta Exitosa |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/intelligence/slaughter-projections` | Retorna proyecciones individuales y colectivas de salida a faena, días restantes, consumo de MS y anomalías. | `200 OK` (JSON con lista de proyecciones y KPIs) |
| `GET` | `/api/intelligence/rotation-advice` | Evalúa potreros ocupados y descansados, generando recomendaciones de movimiento con fundamento agronómico. | `200 OK` (JSON con potreros y sugerencias de rotación) |
| `GET` | `/api/intelligence/dispatch-audit/{batchId}` | Audita un lote para despacho a frigorífico, verificando carencias y sugiriendo animales limpios alternativos. | `200 OK` (JSON con auditoría y sustitutos limpios) |

### Módulo de Economía & Valuación (`/api/economics`)

| Método | Endpoint | Descripción | Payload / Parámetros |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/economics/summary` | Resumen financiero global: valuación total ($), precio promedio ponderado, margen bruto y costo por kg. | - |
| `GET` | `/api/economics/market-prices` | Lista de precios de mercado por categoría con fecha de última actualización. | - |
| `PUT` | `/api/economics/market-prices/{categoryName}` | Actualiza el precio $/kg para una categoría específica (ej. `Novillito`). | `{"price_per_kg": 2250.0}` |
| `GET` | `/api/economics/batch-margins` | Desglose económico detallado lote por lote (valuación, gasto sanitario, margen por cabeza). | - |

### Módulo de Animales & Trazabilidad (`/api/animals`)

| Método | Endpoint | Descripción | Payload / Parámetros |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/animals` | Lista animales con filtros opcionales. | `?q=AR-1001&category_id=...&paddock_id=...` |
| `GET` | `/api/animals/{id}` | Retorna el detalle completo de un animal, historial de pesajes y estado reproductivo. | - |
| `POST` | `/api/animals` | Da de alta una nueva caravana individual. | `AnimalCreate` (tag, peso, raza, lote, etc.) |
| `POST` | `/api/animals/{id}/weigh` | Registra una nueva pesada en manga y recalcula la GDP. | `{"weight_kg": 340.5, "notes": "...", "operator_name": "..."}` |
| `PUT` | `/api/animals/{id}/status` | Actualiza estado reproductivo, fecha de inseminación o peso objetivo. | `AnimalStatusUpdate` |
| `DELETE`| `/api/animals/{id}` | Elimina el registro del animal. | - |
| `POST` | `/api/animals/bulk-delete` | Eliminación masiva de animales seleccionados. | `{"animal_ids": [...], "deduct_from_batch": true}` |

### Módulo de Hacienda & Lotes (`/api`)

| Método | Endpoint | Descripción |
| :--- | :--- | :--- |
| `GET` | `/api/batches` | Obtiene todos los lotes de hacienda con cabezas y potrero actual. |
| `POST` | `/api/batches` | Crea un nuevo lote con su movimiento inicial en auditoría. |
| `POST` | `/api/batches/move` | Mueve una cantidad de cabezas de un potrero a otro registrando la fecha. |
| `POST` | `/api/batches/quick-counter` | Operaciones rápidas desde el Modo Manga (+1 nacimiento, -1 muerte con causa). |
| `GET` | `/api/paddocks` | Lista todos los potreros con su superficie en hectáreas y estado. |
| `GET` | `/api/categories` | Lista categorías ganaderas (Novillo, Vaca, Ternero, etc.). |

### Módulo Sanitario & Insumos (`/api`)

| Método | Endpoint | Descripción |
| :--- | :--- | :--- |
| `GET` | `/api/health-events` | Lista historial de tratamientos sanitarios con semáforo de carencia. |
| `POST` | `/api/health-events` | Registra aplicación de vacuna/medicamento y calcula fin de carencia. |
| `GET` | `/api/supplies` | Catálogo de insumos con stock por depósito, stock mínimo y costo unitario. |
| `POST` | `/api/supplies/movement` | Registra entrada o salida física de stock en depósito. |

### Despachos & Reportes (`/api`)

| Método | Endpoint | Descripción |
| :--- | :--- | :--- |
| `GET` | `/api/dispatches` | Lista de guías de carga y remitos emitidos. |
| `POST` | `/api/dispatches` | Emisión de guía de transporte con validación estricta de retiro sanitario. |
| `GET` | `/api/reports/stock-csv` | Descarga de planilla de existencias en formato CSV para Excel. |
| `GET` | `/api/backup` | Descarga directa de la base de datos `ganaderia.db`. |
| `GET` | `/actuator/health` | Healthcheck oficial de Spring Boot para monitoreo en producción. |

### Módulo de Autenticación & Multi-Tenancy (`/api/auth`)

| Método | Endpoint | Rol Requerido | Descripción |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/login` | Público | Autenticación con email/password. Retorna Access Token y fija Cookie Refresh HttpOnly. |
| `POST` | `/api/auth/refresh` | Público (Cookie) | Rotación y emisión de nuevo Access Token mediante cookie `agrostock_refresh_token`. |
| `POST` | `/api/auth/logout` | Autenticado | Invalida y expira la cookie de refresco (`Max-Age=0`). |
| `POST` | `/api/auth/register-establishment` | Público | Registro y aprovisionamiento B2B de nueva estancia + usuario inicial OWNER. |
| `GET` | `/api/auth/me` | Autenticado | Consulta la identidad, rol y estancia del usuario activo. |

---

## 🗄️ Modelo de Base de Datos

```mermaid
erDiagram
    establishments ||--o{ paddocks : "contiene"
    establishments ||--o{ warehouses : "contiene"
    paddocks ||--o{ livestock_batches : "aloja"
    livestock_categories ||--o{ livestock_batches : "clasifica"
    livestock_batches ||--o{ individual_animals : "agrupa"
    livestock_batches ||--o{ livestock_movements : "registra"
    livestock_batches ||--o{ health_events : "recibe"
    supplies ||--o{ health_events : "utiliza"
    supplies ||--o{ supply_stocks : "almacena"
    warehouses ||--o{ supply_stocks : "guarda"
    individual_animals ||--o{ animal_events : "historial"
    livestock_categories ||--o{ market_prices : "cotizacion"

    individual_animals {
        string id PK
        string tag_number UK
        string batch_id FK
        string category_id FK
        string paddock_id FK
        string name
        string breed
        string gender
        real weight_kg
        real target_weight_kg
        string reproductive_status
        string insemination_date
        string expected_calving_date
        string slaughter_target_date
        string status
    }

    livestock_batches {
        string id PK
        string paddock_id FK
        string category_id FK
        string name
        int head_count
        real average_weight_kg
    }

    market_prices {
        string category_name PK
        real price_per_kg
        string updated_at
    }

    supplies {
        string id PK
        string name
        string supply_type
        string unit_of_measure
        real min_stock_alert
        int withdrawal_days
        real unit_cost
    }

    health_events {
        string id PK
        string batch_id FK
        string supply_id FK
        string application_date
        string withdrawal_end_date
        int heads_treated
    }
```

---

## 🚀 Instalación y Ejecución Local

### Prerrequisitos
* **Java Development Kit (JDK)**: Versión 21 o superior (compatible con Java 25).
* **Apache Maven**: Versión 3.9+ (el proyecto incluye Maven preconfigurado en `.tools/apache-maven-3.9.9`).

### Ejecución Rápida en Windows (Scripts Provistos)
El repositorio incluye archivos por lotes listos para usar:

1. **Compilar el proyecto**:
   ```cmd
   compile_java.bat
   ```
2. **Ejecutar las pruebas unitarias y de integración**:
   ```cmd
   test_java.bat
   ```
3. **Iniciar el servidor local**:
   ```cmd
   run_java.bat
   ```
   *La aplicación estará disponible en [http://localhost:8000](http://localhost:8000).*

4. **Acceso remoto seguro (Cloudflare Tunnel)**:
   ```cmd
   iniciar_con_cloudflare.bat
   ```
   *Inicia el backend y genera automáticamente una URL HTTPS pública y segura (`https://xxxx.trycloudflare.com`) para acceder desde el teléfono en el campo.*

### Ejecución por Consola Estándar
```bash
# Compilar y empaquetar
mvn clean package -DskipTests

# Iniciar servidor
java -jar target/agrostock-backend-1.0.0.jar --server.port=8000
```

---

## 🐳 Entorno de Producción y Docker

El proyecto incluye soporte nativo para despliegue en contenedores Docker mediante un `Dockerfile` multi-stage optimizado para producción:

### Construcción y Despliegue con Docker Compose
```bash
# Construir e iniciar en segundo plano
docker-compose up -d --build

# Verificar logs
docker-compose logs -f

# Comprobar salud del contenedor
docker-compose ps
```

### Configuración vía Variables de Entorno
El archivo `application.properties` soporta las siguientes variables de entorno:

| Variable | Descripción | Valor por Defecto |
| :--- | :--- | :--- |
| `PORT` | Puerto HTTP del servidor web. | `8000` |
| `SPRING_DATASOURCE_URL` | URL JDBC de la base de datos (SQLite o PostgreSQL). | `jdbc:sqlite:ganaderia.db` |
| `SPRING_PROFILES_ACTIVE` | Perfil activo de Spring (`dev` o `prod`). | `prod` |

### Persistencia y Backups en Producción
* Los datos se almacenan en el volumen Docker `agrostock_data` mapeado a `/app/data/ganaderia.db`.
* Para realizar un backup en caliente seguro sin detener el servicio:
  ```bash
  docker exec -t agrostock_server sqlite3 /app/data/ganaderia.db ".backup /app/data/backup_$(date +%F).db"
  ```

---

## 🧪 Suite de Testing Automatizada

El proyecto cuenta con una cobertura integral de pruebas unitarias y de integración sobre las reglas críticas de negocio ganadero:

```bash
mvn test
```

### Cobertura de Tests Implementados (77/77 Pasando — 100% Cobertura)

La suite cubre exhaustivamente las 3 capas arquitectónicas del sistema:

#### A. Controladores REST (`MockMvc` — 41 Tests)
1. **`AnimalControllerTest` (7 tests)**: Alta (`POST /api/animals`), listado con filtros, detalle por ID, pesaje individual (`/weigh`), estado reproductivo (`/status`), borrado unitario y borrado masivo (`/bulk-delete`).
2. **`AuthControllerTest` (6 tests)**: Login con emisión de JWT y Cookie HttpOnly, refresco de sesión, logout, aprovisionamiento B2B de nueva estancia (`/register-establishment`) y perfil (`/me`) con rechazo 401 y respuesta 200.
3. **`DispatchControllerTest` (4 tests)**: Listado y consulta de remitos, auditoría de carencia farmacológica activa SENASA (`/check-withdrawal`) y emisión oficial de guías DTe.
4. **`EconomicsControllerTest` (4 tests)**: Valuación patrimonial de hacienda en pie, cotizaciones de mercado, actualización de $/kg por categoría y márgenes económicos por lote.
5. **`HealthControllerTest` (2 tests)**: Historial clínico sanitario y registro de tratamientos veterinarios con período de retiro.
6. **`IntelligenceControllerTest` (3 tests)**: Proyecciones a faena con demanda forrajera, recomendaciones agronómicas de rotación forrajera y auditoría de tropas.
7. **`LivestockControllerTest` (10 tests)**: CRUD de lotes de hacienda, conteo instantáneo en Manga Táctil (`/quick-counter`), rotaciones entre potreros (`/move`), potreros, categorías y auditoría histórica.
8. **`SupplyControllerTest` (2 tests)**: Consulta de inventario por depósito y movimientos de almacén (entradas/salidas).
9. **`SummaryControllerTest` (1 test)**: Dashboard unificado de KPIs, carga animal EV/ha y hectáreas en explotación.
10. **`ReportControllerTest` (1 test)**: Generación y descarga de la Planilla Oficial de Existencias en formato CSV con BOM UTF-8 y cabeceras MIME.
11. **`BackupControllerTest` (1 test)**: Descarga de copia de seguridad binaria directa de `ganaderia.db`.

#### B. Servicios de Negocio & Algoritmos Agronómicos (`SQLite In-Memory` — 31 Tests)
1. **`AnimalServiceTest` (3 tests)**: Caravanas RFID únicas, cálculo de Ganancia Diaria de Peso (GDP) y actualización de pesajes.
2. **`AuthServiceTest` (5 tests)**: Hasheo seguro BCrypt, emisión de tokens duales y aprovisionamiento transaccional de estancias.
3. **`DispatchServiceTest` (2 tests)**: Regla de oro SENASA: Bloqueo estricto de faena ante cualquier tratamiento veterinario activo en el lote.
4. **`EconomicsServiceTest` (2 tests)**: Valuación en tiempo real según Mercado Agroganadero de Cañuelas y actualización de pizarras.
5. **`HealthServiceTest` (3 tests)**: Cálculo dinámico de fecha de fin de carencia (`withdrawal_end_date`), días restantes y consumo automático de fármacos en stock.
6. **`IntelligenceServiceTest` (3 tests)**: Proyección a faena (meta 420 kg), cálculo de kg MS/d y optimizador de rotación de potreros.
7. **`LivestockServiceTest` (8 tests)**: Trazabilidad de lotes, auditoría de movimientos, Modo Manga Táctil, **bloqueo estricto de conteo negativo (HTTP 400)** y rotaciones.
8. **`SupplyServiceTest` (3 tests)**: Control de stock por depósito, trazabilidad de lotes/vencimiento y **bloqueo por quiebre de stock insuficiente (HTTP 400)**.
9. **`SummaryServiceTest` (1 test)**: Semáforo de pastoreo rotativo, cálculo de EV/ha y alertas de sobrepastoreo crítico.
10. **`ReportServiceTest` (1 test)**: Planilla oficial con Byte Order Mark (BOM UTF-8) compatible con Microsoft Excel sin distorsión de caracteres.

#### C. Seguridad Criptográfica, Rate Limiting & RBAC (11 Tests)
1. **`SecurityRbacTest` (8 tests)**:
   * Generación y validación de tokens JWT para los 4 roles RBAC (`OWNER`, `VET`, `FOREMAN`, `VIEWER`).
   * Rechazo de tokens manipulados, truncados o expirados.
   * Aislamiento estricto de inquilinos en memoria mediante `TenantContext` (`ThreadLocal`) resistente a concurrencia en Tomcat.
   * Intercepción y limpieza obligatoria en `TenantFilter`.
   * Verificación de separación estricta de autoridades del rol `VIEWER`.
2. **`LoginRateLimiterTest` (3 tests)**:
   * Mitigación de fuerza bruta: bloqueo tras 5 intentos fallidos consecutivos en 1 minuto.
   * Tiempo de bloqueo temporal de 15 minutos (HTTP 429).
   * Reinicio instantáneo del contador tras autenticación exitosa.

Para más detalles, consulte la guía completa en **[06. Suite de Testing Automatizada & Auditoría de Calidad](docs/06-suite-testing-auditoria.md)**.

---

## 🔄 Pipeline CI/CD

El archivo `.github/workflows/ci.yml` automatiza la integración continua en cada `push` o `pull_request` a las ramas `main` o `master`:

1. **Checkout** del código fuente.
2. Configuración de **JDK 21 Temurin**.
3. Ejecución obligatoria de la suite completa con `mvn clean test`.
4. Compilación del artefacto JAR final de producción.
5. Publicación del artefacto compilado para despliegue.

---

## 📄 Licencia y Derechos

Propiedad de **AgroStock Ganadero**. Todos los derechos reservados. Desarrollado con tecnología Java Spring Boot y estándares AgTech modernos.
