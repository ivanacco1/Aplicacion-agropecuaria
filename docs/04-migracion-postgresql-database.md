# 🐘 Migración a PostgreSQL & Gestión de Base de Datos

## 1. Esquema Relacional PostgreSQL 15+

El script oficial de migración está ubicado en la raíz del repositorio: [migration-postgres.sql](file:///e:/Projecto1/migration-postgres.sql).

### Diferencias Clave: SQLite vs. PostgreSQL Multi-Tenant

| Aspecto | SQLite Local (`ganaderia.db`) | PostgreSQL Cloud Multi-Tenant |
| :--- | :--- | :--- |
| **Identificadores (PKs)** | Cadenas de texto arbitrarias (`TEXT`) | **UUID v4 Nativo** (`gen_random_uuid()`) |
| **Aislamiento** | Monousuario local en archivo único | **`tenant_id UUID` + Row Level Security (RLS)** |
| **Manejo de Fechas** | Strings ISO-8601 (`TEXT`) | **`DATE` y `TIMESTAMPTZ` con zona horaria** |
| **Precisión Decimal** | `REAL` (coma flotante binaria IEEE) | **`NUMERIC(12, 2)` (precisión fija sin redondeo)** |
| **Concurrencia** | Bloqueo a nivel de archivo (WAL) | **MVCC (Multi-Version Concurrency Control) por fila** |
| **Escalabilidad** | Limitado al disco del equipo local | **Clúster gestionado con réplicas de lectura** |

---

## 2. Guía Paso a Paso de Migración ETL desde SQLite

Para migrar los datos existentes de una instalación de campo monousuario (`ganaderia.db`) al nuevo PostgreSQL corporativo, siga este procedimiento:

### Paso 1: Exportar las tablas de SQLite a formato CSV delimitado
Desde una terminal PowerShell o Bash en la carpeta donde reside `ganaderia.db`:

```bash
# Exportar tablas maestras y de negocio a archivos temporales CSV
sqlite3 ganaderia.db -header -csv "SELECT * FROM paddocks;" > paddocks.csv
sqlite3 ganaderia.db -header -csv "SELECT * FROM livestock_categories;" > categories.csv
sqlite3 ganaderia.db -header -csv "SELECT * FROM livestock_batches;" > batches.csv
sqlite3 ganaderia.db -header -csv "SELECT * FROM supplies;" > supplies.csv
sqlite3 ganaderia.db -header -csv "SELECT * FROM supply_stocks;" > supply_stocks.csv
sqlite3 ganaderia.db -header -csv "SELECT * FROM individual_animals;" > animals.csv
sqlite3 ganaderia.db -header -csv "SELECT * FROM animal_events;" > animal_events.csv
sqlite3 ganaderia.db -header -csv "SELECT * FROM dispatch_notes;" > dispatches.csv
sqlite3 ganaderia.db -header -csv "SELECT * FROM market_prices;" > prices.csv
```

---

### Paso 2: Ejecutar el Esquema DDL y RLS en PostgreSQL
Conéctese a su instancia de PostgreSQL (local o en la nube) y ejecute el script maestro:

```bash
psql -h localhost -p 5432 -U postgres -d agrostock_db -f migration-postgres.sql
```

El script:
1. Activa las extensiones `"uuid-ossp"` y `"pgcrypto"`.
2. Crea las tablas SaaS (`tenants`, `users`, `refresh_tokens`).
3. Crea las 13 tablas de negocio con la columna `tenant_id UUID NOT NULL`.
4. Habilita y fuerza `ROW LEVEL SECURITY (RLS)` con políticas restrictivas.
5. Inserta el tenant semilla de Don Pedro (`00000000-0000-0000-0000-000000000001`) y sus 4 usuarios iniciales.

---

### Paso 3: Carga en Tablas de Staging y Asignación de Tenant

En PostgreSQL, cree tablas temporales de staging sin restricciones para importar los CSVs de SQLite y luego trasládelos asignándoles el UUID del inquilino:

```sql
-- Conectado como superusuario a la base de datos
BEGIN;

-- 1. Crear tabla temporal para recibir los animales del CSV
CREATE TEMP TABLE staging_animals (
    id TEXT,
    tag_number TEXT,
    batch_id TEXT,
    category_id TEXT,
    paddock_id TEXT,
    name TEXT,
    breed TEXT,
    gender TEXT,
    birth_date TEXT,
    weight_kg NUMERIC,
    status TEXT,
    rfid_chip TEXT,
    notes TEXT,
    reproductive_status TEXT,
    insemination_date TEXT,
    expected_calving_date TEXT,
    slaughter_target_date TEXT,
    target_weight_kg NUMERIC,
    created_at TEXT,
    updated_at TEXT
);

-- 2. Copiar desde el archivo CSV exportado
\copy staging_animals FROM 'animals.csv' WITH (FORMAT csv, HEADER true);

-- 3. Insertar en la tabla definitiva asignando el tenant_id de Don Pedro
INSERT INTO individual_animals (
    id,
    tenant_id,
    tag_number,
    name,
    breed,
    gender,
    weight_kg,
    status,
    rfid_chip,
    reproductive_status,
    target_weight_kg
)
SELECT
    uuid_generate_v5('00000000-0000-0000-0000-000000000001'::uuid, id),
    '00000000-0000-0000-0000-000000000001'::uuid,
    tag_number,
    name,
    breed,
    COALESCE(gender, 'macho'),
    COALESCE(weight_kg, 0.0),
    COALESCE(status, 'activo'),
    rfid_chip,
    COALESCE(reproductive_status, 'normal'),
    COALESCE(target_weight_kg, 420.0)
FROM staging_animals
ON CONFLICT (tenant_id, tag_number) DO NOTHING;

COMMIT;
```

---

## 3. Pruebas de Verificación de Aislamiento RLS en Vivo

Para auditar y validar empíricamente que una estancia no puede ver los datos de otra:

```sql
-- CASO 1: Simular conexión del Establecimiento Don Pedro
SET LOCAL app.current_tenant_id = '00000000-0000-0000-0000-000000000001';

SELECT count(*) AS total_animales_don_pedro FROM individual_animals;
-- Resultado: Retorna el número real de animales de Don Pedro.

-- CASO 2: Simular conexión de un competidor o estancia vecina
SET LOCAL app.current_tenant_id = 'ffffffff-ffff-ffff-ffff-ffffffffffff';

SELECT count(*) AS total_animales_competidor FROM individual_animals;
-- Resultado: 0 (Aislamiento absoluto garantizado por el motor PostgreSQL)

-- CASO 3: Intento de insertar datos fingiendo otro tenant
INSERT INTO individual_animals (tenant_id, tag_number, breed, gender)
VALUES ('00000000-0000-0000-0000-000000000001', 'FRAUDE-01', 'Angus', 'macho');
-- Resultado: ERROR: new row violates row-level security policy for table "individual_animals"
```
