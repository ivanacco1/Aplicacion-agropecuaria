# 🧪 06. Suite de Testing Automatizada & Auditoría de Calidad

## 📋 Visión General y Filosofía de Calidad

**AgroStock Ganadero** implementa una estrategia de aseguramiento de calidad (QA) y pruebas automatizadas diseñada para garantizar la integridad operativa, la seguridad multi-tenant y la exactitud agronómica.

La suite se compone de **77 pruebas automatizadas (100% exitosas)** ejecutables en menos de **9 segundos**, sin dependencias de servicios externos ni bases de datos activas en el sistema anfitrión:

* **Controladores REST (`MockMvc`)**: Validación de contratos HTTP (200, 201, 400, 401, 404), esquemas JSON, serialización de DTOs y encabezados HTTP (descargas de archivos binarios y reportes CSV con BOM UTF-8).
* **Capa de Servicios de Negocio (`SQLite In-Memory`)**: Pruebas de integración directa contra bases de datos SQLite en memoria (`jdbc:sqlite::memory:`), asegurando aislamiento total entre ejecuciones y verificación matemática de modelos ganaderos.
* **Seguridad Criptográfica & Multi-Tenant**: Validación de tokens JWT (JJWT 0.12.6), aislamiento estricto de hilos (`TenantContext` vía `ThreadLocal`) y filtros interceptores (`TenantFilter`).

```mermaid
graph TD
    subgraph Suite ["Suite de Testing Automatizada (77 Tests)"]
        Controllers["Controladores REST (MockMvc) - 41 Tests"]
        Services["Servicios de Negocio (SQLite In-Memory) - 31 Tests"]
        Security["Seguridad & Multi-Tenancy - 5 Tests"]
    end

    Controllers --> Fast["Ejecución Rápida en Memoria (~8.2s)"]
    Services --> Fast
    Security --> Fast
    Fast --> CI["Pipeline CI/CD (GitHub Actions)"]
```

---

## 🏗️ Desglose de Cobertura por Capa

### 1. Controladores REST (`src/test/java/com/agrostock/controller/`)

| Clase de Test | Tests | Endpoints y Casos Verificados |
| :--- | :---: | :--- |
| **`AnimalControllerTest`** | 7 | Listado (`/api/animals`), detalle por ID, alta con caravana RFID (`POST`), pesaje en manga (`/weigh`), cambio de estado reproductivo (`/status`), borrado individual y borrado masivo (`/bulk-delete`). |
| **`AuthControllerTest`** | 6 | Inicio de sesión (`/login`), renovación por cookie HttpOnly (`/refresh`), logout (`/logout`), aprovisionamiento de nueva estancia (`/register-establishment`) y consulta de usuario actual (`/me`) rechazando con 401 anónimo y aceptando con 200 autenticado. |
| **`DispatchControllerTest`** | 4 | Listado y detalle de remitos oficiales, verificación de carencia SENASA (`/check-withdrawal/{batchId}`) y emisión de DTe de hacienda (`POST /api/dispatches`). |
| **`EconomicsControllerTest`** | 4 | Resumen patrimonial en pie (`/summary`), cotizaciones de mercado (`/market-prices`), actualización de cotizaciones por kilo (`PUT`) y márgenes por lote (`/batch-margins`). |
| **`HealthControllerTest`** | 2 | Historial de aplicaciones sanitarias y registro de nuevo tratamiento veterinario con retiro farmacológico (`POST /api/health-events`). |
| **`IntelligenceControllerTest`** | 3 | Proyecciones a faena (`/slaughter-projections`), recomendaciones agronómicas de rotación forrajera (`/rotation-advice`) y auditoría de tropas para despacho. |
| **`LivestockControllerTest`** | 10 | CRUD de lotes (`/batches`), conteo instantáneo en manga táctil (`/quick-counter`), rotación entre potreros (`/move`), catálogo de potreros (`/paddocks`), categorías, depósitos y auditoría de movimientos (`/history`). |
| **`SupplyControllerTest`** | 2 | Stock físico de fármacos e insumos (`/supplies`) y registro de entradas/salidas de almacén (`/movement`). |
| **`SummaryControllerTest`** | 1 | Métricas globales del dashboard (`/api/summary`), carga animal total y hectáreas operativas. |
| **`ReportControllerTest`** | 1 | Descarga de la Planilla Oficial de Existencias Ganaderas en formato CSV con delimitador punto y coma y cabecera de descarga de archivo. |
| **`BackupControllerTest`** | 1 | Descarga de copia de seguridad binaria de la base de datos `ganaderia.db` (`/api/backup`). |

---

### 2. Capa de Servicios de Negocio (`src/test/java/com/agrostock/service/`)

| Clase de Test | Tests | Reglas de Negocio Validadas |
| :--- | :---: | :--- |
| **`AnimalServiceTest`** | 3 | Alta de caravanas RFID únicas, acumulación de pesajes para el cálculo de Ganancia Diaria de Peso (GDP) y actualización de estados del animal. |
| **`AuthServiceTest`** | 5 | Autenticación BCrypt, generación de tokens JWT, emisión de cookie Refresh segura, aprovisionamiento transaccional de tenant y protección contra credenciales inválidas. |
| **`DispatchServiceTest`** | 2 | Detección preventiva de períodos de carencia activa: los lotes limpios avanzan sin advertencias, mientras que los tratados bloquean la salida a frigorífico. |
| **`EconomicsServiceTest`** | 2 | Valuación monetaria en pie ($\text{cabezas} \times \text{peso} \times \text{precio Mercado de Cañuelas}$) y actualización de pizarras. |
| **`HealthServiceTest`** | 3 | Cálculo de la fecha límite de retiro (`withdrawal_end_date`) a partir de los días del prospecto, cálculo dinámico de días restantes y descuento automático de dosis en el depósito de farmacia. |
| **`IntelligenceServiceTest`** | 3 | Algoritmo predictivo de faena (meta 420 kg), cálculo de demanda de materia seca (MS) y recomendador de pastoreo rotativo (potrero sobrecargado $\leftrightarrow$ potrero descansado $\ge 30\text{ días}$). |
| **`LivestockServiceTest`** | 8 | Creación de lotes con registro de auditoría, actualización, borrado en cascada desvinculando caravanas y guías, incrementos en manga táctil, **bloqueo estricto de conteos negativos (HTTP 400)**, traslados forrajeros, bajas por venta/mortandad y alta de potreros. |
| **`SupplyServiceTest`** | 3 | Ingresos de mercadería con lote y vencimiento, consumos de insumos veterinarios y **bloqueo por quiebre de stock insuficiente (HTTP 400)**. |
| **`SummaryServiceTest`** | 1 | Cálculo integral de indicadores ganaderos: carga media EV/ha, semáforo de pastoreo rotativo, insumos bajo punto de reposición y alertas de carencia. |
| **`ReportServiceTest`** | 1 | Generación de planilla CSV con Byte Order Mark (BOM UTF-8 `\uFEFF`) para compatibilidad directa con Microsoft Excel y formateo numérico localizado. |

---

### 3. Seguridad RBAC & Aislamiento Multi-Tenant (`src/test/java/com/agrostock/security/`)

| Clase de Test | Tests | Aspectos de Seguridad Auditados |
| :--- | :---: | :--- |
| **`SecurityRbacTest`** | 5 | * **Tokens JWT**: Generación y extracción de claims (`tenant_id`, `role`, `establishment`, `email`) para los 4 roles RBAC (`OWNER`, `VET`, `FOREMAN`, `VIEWER`).<br>* **Rechazo Criptográfico**: Denegación de tokens manipulados o corruptos.<br>* **Aislamiento ThreadLocal**: Pruebas multihilo que verifican que hilos concurrentes de Tomcat no compartan ni contaminen el `TenantContext`.<br>* **Filtro TenantFilter**: Asociación del inquilino autenticado y limpieza garantizada en bloque `finally`.<br>* **Fallback de Desarrollo**: Soporte seguro de cabecera `X-Tenant-ID`. |

---

## ⚙️ Comandos de Ejecución

### Ejecución Directa en Windows (Script Oficial)
Haga doble clic en el archivo o ejecute desde la terminal:
```powershell
.\test_java.bat
```

### Ejecución con el Maven Wrapper
```powershell
.\.tools\apache-maven-3.9.9\bin\mvn.cmd test
```

### Ejecutar una Clase de Prueba Específica
```powershell
.\.tools\apache-maven-3.9.9\bin\mvn.cmd test -Dtest=SecurityRbacTest
```

---

## 🛡️ Matriz de Control de Acceso (RBAC) Validada

```mermaid
graph LR
    subgraph Roles ["Roles del Sistema"]
        O["👑 OWNER (Dueño)"]
        V["🩺 VET (Veterinario)"]
        F["🤠 FOREMAN (Capataz)"]
        W["👁️ VIEWER (Inversor)"]
    end

    subgraph Endpoints ["Módulos Protegidos"]
        Econ["/api/economics/**"]
        Sanidad["/api/health-events/**"]
        Manga["/api/batches/quick-counter"]
        Dashboard["/api/summary/**"]
    end

    O --> Econ
    O --> Sanidad
    O --> Manga
    O --> Dashboard

    V --> Sanidad
    V --> Dashboard

    F --> Manga
    F --> Dashboard

    W --> Dashboard
```
