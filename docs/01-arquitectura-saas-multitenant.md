# 🏢 Arquitectura SaaS Multi-Tenant & Aislamiento de Datos

## 1. Visión General & Modelo de Negocio B2B

**AgroStock Ganadero** ha evolucionado de una solución monousuario monolítica a una plataforma **SaaS Multi-Tenant B2B (Software as a Service)** alojada en la nube, capaz de prestar servicio a cientos de empresas ganaderas, cabañas y estancias agropecuarias de forma simultánea, segura y eficiente en costos.

```mermaid
graph TD
    subgraph Clientes ["Estancias Clientes (Tenants)"]
        T1["Establecimiento Don Pedro<br/>(Tenant ID: 00000000-...-0001)"]
        T2["Cabaña Los Ombúes<br/>(Tenant ID: a1b2c3d4-...-0002)"]
        T3["Agropecuaria del Sur<br/>(Tenant ID: e5f6a7b8-...-0003)"]
    end

    subgraph Gateway ["Capa de Entrada y Red"]
        Ingress["Cloudflare / Reverse Proxy HTTPS"]
        Tomcat["Spring Boot 3.4 API Gateway (:8080)"]
    end

    subgraph Seguridad ["Contexto y Filtros"]
        AuthFilter["JwtAuthenticationFilter<br/>(Valida Claims & Tenant)"]
        TenantFilter["TenantFilter<br/>(ThreadLocal TenantContext)"]
        Interceptor["TenantDatabaseInterceptor<br/>(SET LOCAL app.current_tenant_id)"]
    end

    subgraph MotorDB ["PostgreSQL 15+ Multi-Tenant"]
        RLS["PostgreSQL Row Level Security (RLS)<br/>POLICY: tenant_id = current_tenant()"]
        Tables[("Tablas Compartidas<br/>(Discriminador: tenant_id UUID)")]
    end

    T1 --> Ingress
    T2 --> Ingress
    T3 --> Ingress
    Ingress --> Tomcat
    Tomcat --> AuthFilter
    AuthFilter --> TenantFilter
    TenantFilter --> Interceptor
    Interceptor --> RLS
    RLS --> Tables
```

---

## 2. Evaluación de Estrategias Multi-Tenant

Para la arquitectura de AgroStock se evaluaron las 3 estrategias canónicas de la industria:

| Criterio de Decisión | Base de Datos por Tenant | Esquema por Tenant | Discriminador por Columna + RLS (Seleccionada) |
| :--- | :--- | :--- | :--- |
| **Aislamiento de Datos** | Físico absoluto | Lógico en catálogo | **Lógico estricto a nivel de Kernel DB** |
| **Costo de Infraestructura** | Extremadamente alto (pools por DB) | Medio / Alto (consumo de RAM del catálogo) | **Óptimo (Pool único HikariCP de 20 conexiones)** |
| **Complejidad de Migraciones** | N scripts DDL ejecutados en bucle | N esquemas a migrar con riesgo de desvío | **1 única migración DDL atómica para todos** |
| **Límite de Inquilinos** | ~50 a 100 DBs por instancia | ~500 esquemas antes de degradar Postgres | **Ilimitado (millones de filas particionadas)** |
| **Copias de Seguridad / Restauración** | Simple a nivel estancia | Compleja | **Filtro selectivo por tenant_id o pg_dump con RLS** |

### Por qué Discriminador + RLS es la Estrategia Superior

En aplicaciones agrícolas y ganaderas, la cantidad de estancias puede crecer de cientos a miles, pero muchas de ellas poseen rodeos de escala moderada (200 a 3,000 cabezas). Separar en esquemas o bases individuales provocaría una fragmentación masiva de conexiones de base de datos y un desperdicio del 80% de los recursos de hardware en reposo.

Al utilizar **Discriminador por Columna (`tenant_id UUID`)** combinado con **PostgreSQL Row Level Security (RLS)** obtenemos lo mejor de ambos mundos:
1. **Eficiencia Máxima de Recursos**: Un solo pool de conexiones `HikariCP` atiende a todos los inquilinos.
2. **Imposibilidad Física de Filtración Cruzada**: El motor PostgreSQL descarta en su planificador interno cualquier registro que no coincida con la variable de sesión `app.current_tenant_id`, incluso si un desarrollador olvida colocar el `WHERE tenant_id = ?` en una consulta manual o reporte ad-hoc.

---

## 3. Implementación del Aislamiento en Spring Boot 3.4

### 3.1 Contexto de Hilo: `TenantContext`
La clase [TenantContext.java](file:///e:/Projecto1/src/main/java/com/agrostock/tenant/TenantContext.java) proporciona un almacenamiento `ThreadLocal<UUID>` donde vive el identificador de la estancia durante el ciclo de vida de la solicitud HTTP:

```java
public final class TenantContext {
    private static final ThreadLocal<UUID> CURRENT_TENANT = new ThreadLocal<>();

    public static void setTenantId(UUID tenantId) { CURRENT_TENANT.set(tenantId); }
    public static UUID getTenantId() { return CURRENT_TENANT.get(); }
    public static void clear() { CURRENT_TENANT.remove(); }
}
```

### 3.2 Interceptor de Seguridad: `TenantFilter`
El filtro [TenantFilter.java](file:///e:/Projecto1/src/main/java/com/agrostock/tenant/TenantFilter.java) se ubica inmediatamente después de `JwtAuthenticationFilter`:

1. Extrae el `tenantId` verificado criptográficamente dentro del token JWT de la sesión.
2. Setea el valor en `TenantContext.setTenantId(tenantId)`.
3. Ejecuta la cadena de filtros en un bloque `try`.
4. En el bloque `finally`, ejecuta obligatoriamente `TenantContext.clear()` para garantizar que los hilos reutilizados del pool de Tomcat no sufran contaminación de contexto (*thread leakage*).

### 3.3 Interceptor de Conexión DB: `TenantDatabaseInterceptor`
Para que PostgreSQL aplique las reglas RLS, el interceptor [TenantDatabaseInterceptor.java](file:///e:/Projecto1/src/main/java/com/agrostock/tenant/TenantDatabaseInterceptor.java) emite en la sesión activa:

```sql
SET LOCAL app.current_tenant_id = '00000000-0000-0000-0000-000000000001';
```

Al utilizar `SET LOCAL`, la variable queda confinada exclusivamente a la transacción actual, reseteándose automáticamente al finalizar la consulta y devolviendo la conexión limpia al pool `HikariCP`.

---

## 4. Políticas de Row Level Security (RLS) en PostgreSQL

En el script [migration-postgres.sql](file:///e:/Projecto1/migration-postgres.sql), cada tabla contiene:

```sql
-- Función de resolución de tenant segura
CREATE OR REPLACE FUNCTION current_tenant() RETURNS UUID AS $$
BEGIN
    RETURN NULLIF(current_setting('app.current_tenant_id', true), '')::UUID;
EXCEPTION
    WHEN OTHERS THEN
        RETURN NULL;
END;
$$ LANGUAGE plpgsql STABLE;

-- Aplicación obligatoria de RLS
ALTER TABLE individual_animals ENABLE ROW LEVEL SECURITY;
ALTER TABLE individual_animals FORCE ROW LEVEL SECURITY;

-- Política RESTRICTIVE para aislamiento absoluto de lectura y escritura
CREATE POLICY tenant_isolation_policy ON individual_animals
    AS RESTRICTIVE
    FOR ALL
    TO PUBLIC
    USING (tenant_id = current_tenant())
    WITH CHECK (tenant_id = current_tenant());
```

> [!IMPORTANT]
> `FORCE ROW LEVEL SECURITY` es vital en ambientes de producción: obliga a que las políticas de filtrado apliquen incluso si el usuario de conexión es el dueño de la tabla (`table owner`), previniendo desvíos por privilegios elevados.

---

## 5. Unicidad de Caravanas y Datos por Tenant

En ganadería tradicional, dos estancias distintas pueden tener un animal con caravana `AR-1001` o emitir la guía de transporte `DTE-0001-2026`.

En un modelo SaaS compartido, las restricciones de unicidad global causarían colisiones. Por ello, todas las restricciones de unicidad están compuestas con el `tenant_id`:

```sql
-- Válido para que cada estancia tenga su propio animal AR-1001
CONSTRAINT uq_tenant_animal_tag UNIQUE (tenant_id, tag_number);

-- Válido para que cada estancia tenga su propia guía DTE-0001
CONSTRAINT uq_tenant_dispatch_number UNIQUE (tenant_id, dispatch_number);

-- Válido para que cada estancia fije su precio de novillito independiente
CONSTRAINT uq_tenant_market_price UNIQUE (tenant_id, category_name);
```
