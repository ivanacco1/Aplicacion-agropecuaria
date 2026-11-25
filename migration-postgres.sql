-- ============================================================================
-- AGROSTOCK GANADERO - SCRIPT DE MIGRACIÓN EMPRESARIAL A POSTGRESQL MULTI-TENANT
-- Arquitectura: Discriminador por Columna (tenant_id UUID) + Row Level Security (RLS)
-- Versión de Motor Soportada: PostgreSQL 14 / 15 / 16 / 17
-- ============================================================================

BEGIN;

-- 1. EXTENSIONES CRIPTOGRÁFICAS Y DE IDENTIFICADORES ÚNICOS
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ============================================================================
-- 2. TABLAS NÚCLEO SAAS (TENANTS, USUARIOS Y SESIONES)
-- ============================================================================

-- Tabla de Establecimientos / Empresas Clientes (Tenants)
CREATE TABLE IF NOT EXISTS tenants (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(150) NOT NULL,
    tax_id VARCHAR(50),                      -- CUIT / RUT / RFC
    renspa VARCHAR(50),                      -- Registro Nacional Sanitario de Productores
    plan_tier VARCHAR(30) DEFAULT 'PRO' CHECK (plan_tier IN ('STARTER', 'PRO', 'ENTERPRISE')),
    max_animals INTEGER DEFAULT 10000,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Tabla de Usuarios con Roles RBAC
CREATE TABLE IF NOT EXISTS users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    email VARCHAR(180) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,     -- BCrypt Hash
    full_name VARCHAR(150) NOT NULL,
    role VARCHAR(30) NOT NULL CHECK (role IN ('OWNER', 'VET', 'FOREMAN', 'VIEWER')),
    phone VARCHAR(50),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    last_login_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Tabla de Tokens de Refresco para Sesiones Prolongadas (30 días)
CREATE TABLE IF NOT EXISTS refresh_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(255) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- ============================================================================
-- 3. TABLAS OPERATIVAS Y DE NEGOCIO (CON TENANT_ID DISCRIMINATOR)
-- ============================================================================

-- Establecimientos Físicos o Campos de la Empresa
CREATE TABLE IF NOT EXISTS establishments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    name VARCHAR(150) NOT NULL,
    location VARCHAR(200),
    total_hectares NUMERIC(10, 2) DEFAULT 0.0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Potreros / Cuarteles de Pastoreo
CREATE TABLE IF NOT EXISTS paddocks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    establishment_id UUID REFERENCES establishments(id) ON DELETE SET NULL,
    name VARCHAR(100) NOT NULL,
    hectares NUMERIC(10, 2) NOT NULL DEFAULT 0.0,
    forage_type VARCHAR(100) DEFAULT 'campo_natural',
    estimated_biomass_kg_dm_ha NUMERIC(10, 2) DEFAULT 1800.0,
    min_residual_kg_dm_ha NUMERIC(10, 2) DEFAULT 800.0,
    max_grazing_days INTEGER,
    min_rest_days INTEGER,
    last_forage_assessment_date DATE,
    geometry_geojson TEXT,
    status VARCHAR(50) DEFAULT 'disponible',
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Depósitos / Galpones
CREATE TABLE IF NOT EXISTS warehouses (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    establishment_id UUID REFERENCES establishments(id) ON DELETE SET NULL,
    name VARCHAR(100) NOT NULL,
    location VARCHAR(150),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Categorías Ganaderas (Ternero, Novillito, Vaca de Cría, etc.)
CREATE TABLE IF NOT EXISTS livestock_categories (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    name VARCHAR(100) NOT NULL,
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_tenant_livestock_category UNIQUE (tenant_id, name)
);

-- Lotes de Hacienda (Rodeos Colectivos)
CREATE TABLE IF NOT EXISTS livestock_batches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    name VARCHAR(100) NOT NULL,
    category_id UUID REFERENCES livestock_categories(id),
    paddock_id UUID REFERENCES paddocks(id),
    head_count INTEGER NOT NULL DEFAULT 0 CHECK (head_count >= 0),
    average_weight_kg NUMERIC(8, 2) DEFAULT 0.0,
    physiological_state VARCHAR(50) DEFAULT 'general',
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Movimientos de Hacienda entre Potreros
CREATE TABLE IF NOT EXISTS livestock_movements (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    batch_id UUID NOT NULL REFERENCES livestock_batches(id) ON DELETE CASCADE,
    origin_paddock_id UUID REFERENCES paddocks(id),
    destination_paddock_id UUID NOT NULL REFERENCES paddocks(id),
    movement_date TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    operator_name VARCHAR(100),
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Insumos Veterinarios y Raciones
CREATE TABLE IF NOT EXISTS supplies (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    name VARCHAR(150) NOT NULL,
    type VARCHAR(50) NOT NULL,              -- 'veterinario', 'alimento', 'agroquimico'
    unit_of_measure VARCHAR(30) NOT NULL,   -- 'dosis', 'ml', 'kg', 'bolsa'
    withdrawal_days INTEGER DEFAULT 0,      -- Tiempo de carencia en carne/leche
    unit_cost NUMERIC(12, 2) DEFAULT 0.0,   -- Costo por unidad de medida
    min_stock_alert NUMERIC(10, 2) DEFAULT 0.0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_tenant_supply_name UNIQUE (tenant_id, name)
);

-- Stock de Insumos por Depósito
CREATE TABLE IF NOT EXISTS supply_stocks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    supply_id UUID NOT NULL REFERENCES supplies(id) ON DELETE CASCADE,
    warehouse_id UUID NOT NULL REFERENCES warehouses(id) ON DELETE CASCADE,
    current_quantity NUMERIC(12, 2) NOT NULL DEFAULT 0.0,
    lot_number VARCHAR(80),
    expiration_date DATE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Eventos Sanitarios Grupales
CREATE TABLE IF NOT EXISTS health_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    batch_id UUID NOT NULL REFERENCES livestock_batches(id) ON DELETE CASCADE,
    supply_id UUID NOT NULL REFERENCES supplies(id),
    event_type VARCHAR(50) NOT NULL,        -- 'vacunacion', 'desparasitacion', 'tratamiento'
    applied_date DATE NOT NULL DEFAULT CURRENT_DATE,
    dose_per_head NUMERIC(8, 2) NOT NULL,
    total_doses NUMERIC(10, 2) NOT NULL,
    operator_name VARCHAR(100),
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Calendario Sanitario Preventivo y Campañas Obligatorias
CREATE TABLE IF NOT EXISTS sanitary_campaigns (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    name VARCHAR(150) NOT NULL,
    campaign_type VARCHAR(50) NOT NULL,     -- 'aftosa', 'brucelosis', 'carbunclo', 'clostridiales', 'desparasitacion', 'otro'
    target_batch_id UUID REFERENCES livestock_batches(id) ON DELETE SET NULL,
    target_category_id UUID REFERENCES livestock_categories(id) ON DELETE SET NULL,
    supply_id UUID REFERENCES supplies(id),
    dose_per_head NUMERIC(8, 2) DEFAULT 2.0,
    scheduled_date DATE NOT NULL,
    recurrence_days INTEGER DEFAULT 0,
    status VARCHAR(30) NOT NULL DEFAULT 'pendiente' CHECK (status IN ('pendiente', 'completada', 'vencida', 'cancelada')),
    completed_date DATE,
    generated_health_event_id UUID REFERENCES health_events(id) ON DELETE SET NULL,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Animales Individuales (Trazabilidad Individual por Caravana / RFID)
CREATE TABLE IF NOT EXISTS individual_animals (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    tag_number VARCHAR(50) NOT NULL,
    batch_id UUID REFERENCES livestock_batches(id) ON DELETE SET NULL,
    category_id UUID REFERENCES livestock_categories(id),
    paddock_id UUID REFERENCES paddocks(id),
    name VARCHAR(100),
    breed VARCHAR(80) NOT NULL,
    gender VARCHAR(20) NOT NULL CHECK (gender IN ('macho', 'hembra')),
    birth_date DATE,
    weight_kg NUMERIC(8, 2) DEFAULT 0.0,
    status VARCHAR(30) DEFAULT 'activo' CHECK (status IN ('activo', 'vendido', 'trasladado', 'muerto', 'faenado')),
    rfid_chip VARCHAR(80),
    reproductive_status VARCHAR(40) DEFAULT 'normal', -- 'vacia', 'prenada', 'inseminada', 'parida'
    insemination_date DATE,
    expected_calving_date DATE,
    slaughter_target_date DATE,
    target_weight_kg NUMERIC(8, 2) DEFAULT 420.0,
    mother_id UUID REFERENCES individual_animals(id) ON DELETE SET NULL,
    father_id UUID REFERENCES individual_animals(id) ON DELETE SET NULL,
    pregnancy_stage VARCHAR(30),
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_tenant_animal_tag UNIQUE (tenant_id, tag_number)
);

-- Historial Clínico y de Pesaje Individual
CREATE TABLE IF NOT EXISTS animal_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    animal_id UUID NOT NULL REFERENCES individual_animals(id) ON DELETE CASCADE,
    event_type VARCHAR(50) NOT NULL,        -- 'pesaje', 'tacto', 'vacuna', 'tratamiento', 'parto', 'despacho'
    event_date DATE DEFAULT CURRENT_DATE,
    weight_kg NUMERIC(8, 2),
    supply_id UUID REFERENCES supplies(id),
    dose NUMERIC(8, 2),
    withdrawal_end_date DATE,
    warehouse_id UUID REFERENCES warehouses(id),
    operator_name VARCHAR(100),
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Guías Oficiales de Despacho de Hacienda (DTe)
CREATE TABLE IF NOT EXISTS dispatch_notes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    dispatch_number VARCHAR(50) NOT NULL,
    destination_type VARCHAR(50) NOT NULL,  -- 'frigorifico', 'mercado', 'invernada', 'remate'
    destination_name VARCHAR(150) NOT NULL,
    destination_locality VARCHAR(120),
    transport_name VARCHAR(120),
    driver_name VARCHAR(120) NOT NULL,
    driver_dni VARCHAR(30),
    truck_plate VARCHAR(30) NOT NULL,
    batch_id UUID REFERENCES livestock_batches(id),
    category_id UUID REFERENCES livestock_categories(id),
    origin_paddock_id UUID REFERENCES paddocks(id),
    head_count INTEGER NOT NULL CHECK (head_count > 0),
    average_weight_kg NUMERIC(8, 2),
    total_weight_kg NUMERIC(12, 2),
    has_active_withdrawal BOOLEAN DEFAULT FALSE,
    withdrawal_warning_text TEXT,
    operator_name VARCHAR(100),
    notes TEXT,
    external_dte_number VARCHAR(80),
    dispatch_date TIMESTAMPTZ DEFAULT clock_timestamp(),
    created_at TIMESTAMPTZ DEFAULT clock_timestamp(),
    CONSTRAINT uq_tenant_dispatch_number UNIQUE (tenant_id, dispatch_number)
);

-- Caravanas Individuales Embarcadas por Remito de Despacho
CREATE TABLE IF NOT EXISTS dispatch_note_animals (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    dispatch_note_id UUID NOT NULL REFERENCES dispatch_notes(id) ON DELETE CASCADE,
    animal_id UUID NOT NULL REFERENCES individual_animals(id),
    tag_number VARCHAR(50) NOT NULL,
    weight_kg NUMERIC(8, 2),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_tenant_dispatch_animal UNIQUE (tenant_id, dispatch_note_id, animal_id)
);

-- Servicios / Entores y Raspaje Venéreo de Toros
CREATE TABLE IF NOT EXISTS breeding_seasons (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    name VARCHAR(150) NOT NULL,
    female_batch_id UUID NOT NULL REFERENCES livestock_batches(id) ON DELETE CASCADE,
    start_date DATE NOT NULL,
    end_date DATE,
    service_type VARCHAR(40) DEFAULT 'servicio_natural',
    bull_count INTEGER DEFAULT 0,
    venereal_test_status VARCHAR(40) DEFAULT 'pendiente',
    venereal_test_date DATE,
    status VARCHAR(30) DEFAULT 'activo',
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE IF NOT EXISTS breeding_season_bulls (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    breeding_season_id UUID NOT NULL REFERENCES breeding_seasons(id) ON DELETE CASCADE,
    animal_id UUID NOT NULL REFERENCES individual_animals(id) ON DELETE CASCADE,
    tag_number VARCHAR(50) NOT NULL,
    CONSTRAINT uq_tenant_season_bull UNIQUE (tenant_id, breeding_season_id, animal_id)
);

-- Tactos / Ecografías (Cabeza, Cuerpo, Cola, Vacía)
CREATE TABLE IF NOT EXISTS pregnancy_checks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    breeding_season_id UUID REFERENCES breeding_seasons(id) ON DELETE SET NULL,
    batch_id UUID REFERENCES livestock_batches(id) ON DELETE CASCADE,
    animal_id UUID REFERENCES individual_animals(id) ON DELETE SET NULL,
    check_date DATE NOT NULL,
    result VARCHAR(30) NOT NULL CHECK (result IN ('cabeza', 'cuerpo', 'cola', 'vacia')),
    heads_checked INTEGER DEFAULT 1 CHECK (heads_checked > 0),
    operator_name VARCHAR(100),
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Precios de Referencia de Mercado por Categoría
CREATE TABLE IF NOT EXISTS market_prices (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    category_name VARCHAR(100) NOT NULL,
    price_per_kg NUMERIC(10, 2) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_tenant_market_price UNIQUE (tenant_id, category_name)
);

-- Compras de Hacienda / Reposición
CREATE TABLE IF NOT EXISTS livestock_purchases (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    batch_id UUID REFERENCES livestock_batches(id) ON DELETE SET NULL,
    category_id UUID REFERENCES livestock_categories(id),
    purchase_date DATE NOT NULL,
    supplier_name VARCHAR(150),
    head_count INTEGER NOT NULL CHECK (head_count > 0),
    total_weight_kg NUMERIC(12, 2) NOT NULL CHECK (total_weight_kg > 0),
    price_per_kg NUMERIC(12, 2) NOT NULL CHECK (price_per_kg > 0),
    freight_cost NUMERIC(12, 2) DEFAULT 0.0,
    commission_cost NUMERIC(12, 2) DEFAULT 0.0,
    total_cost NUMERIC(14, 2) NOT NULL,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Liquidaciones Reales de Venta (Frigorífico / Remate / Directa)
CREATE TABLE IF NOT EXISTS sale_settlements (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    dispatch_note_id UUID REFERENCES dispatch_notes(id) ON DELETE SET NULL,
    batch_id UUID REFERENCES livestock_batches(id) ON DELETE SET NULL,
    settlement_date DATE NOT NULL,
    buyer_name VARCHAR(150) NOT NULL,
    head_count INTEGER NOT NULL CHECK (head_count > 0),
    live_weight_kg NUMERIC(12, 2) NOT NULL CHECK (live_weight_kg > 0),
    carcass_weight_kg NUMERIC(12, 2),
    dressing_pct NUMERIC(5, 2),
    price_per_kg NUMERIC(12, 2) NOT NULL CHECK (price_per_kg > 0),
    gross_amount NUMERIC(14, 2) NOT NULL,
    commission_amount NUMERIC(12, 2) DEFAULT 0.0,
    freight_amount NUMERIC(12, 2) DEFAULT 0.0,
    tax_amount NUMERIC(12, 2) DEFAULT 0.0,
    net_amount NUMERIC(14, 2) NOT NULL,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Costos Fijos y Estructura del Establecimiento
CREATE TABLE IF NOT EXISTS fixed_operating_costs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    establishment_id UUID REFERENCES establishments(id) ON DELETE SET NULL,
    cost_category VARCHAR(60) NOT NULL,
    description VARCHAR(200) NOT NULL,
    amount NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    cost_date DATE NOT NULL,
    period_month VARCHAR(7),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Registro de Lluvias / Pluviometría
CREATE TABLE IF NOT EXISTS rainfall_records (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    establishment_id UUID REFERENCES establishments(id) ON DELETE SET NULL,
    paddock_id UUID REFERENCES paddocks(id) ON DELETE SET NULL,
    record_date DATE NOT NULL,
    millimeters NUMERIC(8, 2) NOT NULL CHECK (millimeters >= 0),
    operator_name VARCHAR(100),
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Infraestructura y Mantenimiento por Potrero (Aguadas, Molinos, Alambrados)
CREATE TABLE IF NOT EXISTS paddock_infrastructure (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    paddock_id UUID NOT NULL REFERENCES paddocks(id) ON DELETE CASCADE,
    asset_type VARCHAR(50) NOT NULL,
    name VARCHAR(150) NOT NULL,
    condition_status VARCHAR(40) NOT NULL DEFAULT 'operativo',
    last_inspection_date DATE,
    reported_by VARCHAR(100),
    notes TEXT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- ============================================================================
-- 4. ÍNDICES DE ALTO RENDIMIENTO (OPTIMIZACIÓN DE TENANT FILTERING)
-- ============================================================================

CREATE INDEX IF NOT EXISTS idx_users_tenant_email ON users(tenant_id, email);
CREATE INDEX IF NOT EXISTS idx_users_email ON users(email);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user ON refresh_tokens(user_id);

CREATE INDEX IF NOT EXISTS idx_establishments_tenant ON establishments(tenant_id);
CREATE INDEX IF NOT EXISTS idx_paddocks_tenant ON paddocks(tenant_id);
CREATE INDEX IF NOT EXISTS idx_warehouses_tenant ON warehouses(tenant_id);
CREATE INDEX IF NOT EXISTS idx_categories_tenant ON livestock_categories(tenant_id);
CREATE INDEX IF NOT EXISTS idx_batches_tenant ON livestock_batches(tenant_id);
CREATE INDEX IF NOT EXISTS idx_movements_tenant ON livestock_movements(tenant_id, movement_date DESC);
CREATE INDEX IF NOT EXISTS idx_supplies_tenant ON supplies(tenant_id);
CREATE INDEX IF NOT EXISTS idx_supply_stocks_tenant ON supply_stocks(tenant_id);
CREATE INDEX IF NOT EXISTS idx_health_events_tenant ON health_events(tenant_id, applied_date DESC);
CREATE INDEX IF NOT EXISTS idx_sanitary_campaigns_tenant ON sanitary_campaigns(tenant_id, scheduled_date ASC);
CREATE INDEX IF NOT EXISTS idx_animals_tenant_tag ON individual_animals(tenant_id, tag_number);
CREATE INDEX IF NOT EXISTS idx_animals_tenant_status ON individual_animals(tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_animal_events_tenant ON animal_events(tenant_id, animal_id);
CREATE INDEX IF NOT EXISTS idx_dispatches_tenant ON dispatch_notes(tenant_id, dispatch_date DESC);
CREATE INDEX IF NOT EXISTS idx_dispatch_note_animals_tenant ON dispatch_note_animals(tenant_id, dispatch_note_id);
CREATE INDEX IF NOT EXISTS idx_breeding_seasons_tenant ON breeding_seasons(tenant_id, start_date DESC);
CREATE INDEX IF NOT EXISTS idx_breeding_season_bulls_tenant ON breeding_season_bulls(tenant_id, breeding_season_id);
CREATE INDEX IF NOT EXISTS idx_pregnancy_checks_tenant ON pregnancy_checks(tenant_id, check_date DESC);
CREATE INDEX IF NOT EXISTS idx_market_prices_tenant ON market_prices(tenant_id);
CREATE INDEX IF NOT EXISTS idx_livestock_purchases_tenant ON livestock_purchases(tenant_id, purchase_date DESC);
CREATE INDEX IF NOT EXISTS idx_sale_settlements_tenant ON sale_settlements(tenant_id, settlement_date DESC);
CREATE INDEX IF NOT EXISTS idx_fixed_operating_costs_tenant ON fixed_operating_costs(tenant_id, cost_date DESC);
CREATE INDEX IF NOT EXISTS idx_rainfall_records_tenant ON rainfall_records(tenant_id, record_date DESC);
CREATE INDEX IF NOT EXISTS idx_paddock_infrastructure_tenant ON paddock_infrastructure(tenant_id, paddock_id);

-- ============================================================================
-- 5. CONFIGURACIÓN DE POSTGRESQL ROW LEVEL SECURITY (RLS) NATIVO
-- ============================================================================

-- Función utilitaria para obtener el tenant de la sesión actual de forma segura
CREATE OR REPLACE FUNCTION current_tenant() RETURNS UUID AS $$
BEGIN
    RETURN NULLIF(current_setting('app.current_tenant_id', true), '')::UUID;
EXCEPTION
    WHEN OTHERS THEN
        RETURN NULL;
END;
$$ LANGUAGE plpgsql STABLE;

-- Macro / Aplicación de RLS estricto a cada una de las tablas del SaaS
DO $$
DECLARE
    tbl text;
    tenant_tables text[] := ARRAY[
        'establishments',
        'paddocks',
        'warehouses',
        'livestock_categories',
        'livestock_batches',
        'livestock_movements',
        'supplies',
        'supply_stocks',
        'health_events',
        'sanitary_campaigns',
        'individual_animals',
        'animal_events',
        'dispatch_notes',
        'dispatch_note_animals',
        'breeding_seasons',
        'breeding_season_bulls',
        'pregnancy_checks',
        'market_prices',
        'livestock_purchases',
        'sale_settlements',
        'fixed_operating_costs',
        'rainfall_records',
        'paddock_infrastructure'
    ];
BEGIN
    FOREACH tbl IN ARRAY tenant_tables
    LOOP
        -- Activar RLS
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY;', tbl);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY;', tbl);

        -- Eliminar política anterior si existe
        EXECUTE format('DROP POLICY IF EXISTS tenant_isolation_policy ON %I;', tbl);

        -- Crear política de aislamiento estricto (Lectura y Escritura)
        EXECUTE format(
            'CREATE POLICY tenant_isolation_policy ON %I
             AS RESTRICTIVE
             FOR ALL
             TO PUBLIC
             USING (tenant_id = current_tenant())
             WITH CHECK (tenant_id = current_tenant());',
            tbl
        );
    END LOOP;
END $$;

-- RLS especial para tabla users (un usuario solo ve usuarios de su propio tenant)
ALTER TABLE users ENABLE ROW LEVEL SECURITY;
ALTER TABLE users FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS users_tenant_isolation ON users;
CREATE POLICY users_tenant_isolation ON users
    AS RESTRICTIVE
    FOR ALL
    TO PUBLIC
    USING (tenant_id = current_tenant())
    WITH CHECK (tenant_id = current_tenant());

-- ============================================================================
-- 6. DATOS SEMILLA (SEED DATA) PARA INICIO INMEDIATO DE OPERACIONES
-- ============================================================================

-- Tenant Semilla Inicial (Migración de 'ganaderia.db' de Don Pedro)
INSERT INTO tenants (id, name, tax_id, renspa, plan_tier, active)
VALUES (
    '00000000-0000-0000-0000-000000000001'::uuid,
    'Establecimiento Don Pedro',
    '30-71234567-8',
    '01.002.0.00345/00',
    'ENTERPRISE',
    TRUE
) ON CONFLICT (id) DO NOTHING;

-- Usuarios Iniciales con los 4 Roles RBAC (Password por defecto: 'password123')
-- Hash BCrypt: $2a$10$wKq9f2R7/4KjC7QZ90xU1e4e11nF4W3qFp/zO/i9Gq.3wXf2/z9cK
INSERT INTO users (id, tenant_id, email, password_hash, full_name, role, active)
VALUES
(
    '10000000-0000-0000-0000-000000000001'::uuid,
    '00000000-0000-0000-0000-000000000001'::uuid,
    'owner@agrostock.com',
    '$2a$10$wKq9f2R7/4KjC7QZ90xU1e4e11nF4W3qFp/zO/i9Gq.3wXf2/z9cK',
    'Juan Pedro Hernandez (Dueño / Owner)',
    'OWNER',
    TRUE
),
(
    '10000000-0000-0000-0000-000000000002'::uuid,
    '00000000-0000-0000-0000-000000000001'::uuid,
    'vet@agrostock.com',
    '$2a$10$wKq9f2R7/4KjC7QZ90xU1e4e11nF4W3qFp/zO/i9Gq.3wXf2/z9cK',
    'Dra. Sofía Martínez (Veterinaria)',
    'VET',
    TRUE
),
(
    '10000000-0000-0000-0000-000000000003'::uuid,
    '00000000-0000-0000-0000-000000000001'::uuid,
    'capataz@agrostock.com',
    '$2a$10$wKq9f2R7/4KjC7QZ90xU1e4e11nF4W3qFp/zO/i9Gq.3wXf2/z9cK',
    'Esteban Benítez (Capataz de Manga)',
    'FOREMAN',
    TRUE
),
(
    '10000000-0000-0000-0000-000000000004'::uuid,
    '00000000-0000-0000-0000-000000000001'::uuid,
    'inversor@agrostock.com',
    '$2a$10$wKq9f2R7/4KjC7QZ90xU1e4e11nF4W3qFp/zO/i9Gq.3wXf2/z9cK',
    'Fondo Inversor AgroPampa (Auditor)',
    'VIEWER',
    TRUE
)
ON CONFLICT (email) DO NOTHING;

-- Precios de Referencia Base para el Tenant Don Pedro
INSERT INTO market_prices (tenant_id, category_name, price_per_kg)
VALUES
    ('00000000-0000-0000-0000-000000000001'::uuid, 'Ternero', 2450.00),
    ('00000000-0000-0000-0000-000000000001'::uuid, 'Ternera', 2350.00),
    ('00000000-0000-0000-0000-000000000001'::uuid, 'Novillito', 2200.00),
    ('00000000-0000-0000-0000-000000000001'::uuid, 'Novillo', 2100.00),
    ('00000000-0000-0000-0000-000000000001'::uuid, 'Vaquillona', 2050.00),
    ('00000000-0000-0000-0000-000000000001'::uuid, 'Vaca de Cría', 1450.00),
    ('00000000-0000-0000-0000-000000000001'::uuid, 'Toro', 1600.00)
ON CONFLICT (tenant_id, category_name) DO NOTHING;

COMMIT;

-- ============================================================================
-- 7. GUÍA Y SCRIPTS ETL PARA MIGRACIÓN DE DATOS DESDE SQLite ('ganaderia.db')
-- ============================================================================
/*
PASO A: Exportación desde SQLite a archivos CSV:
    sqlite3 ganaderia.db ".headers on" ".mode csv" ".output individual_animals.csv" "SELECT * FROM individual_animals;"
    sqlite3 ganaderia.db ".headers on" ".mode csv" ".output livestock_batches.csv" "SELECT * FROM livestock_batches;"
    sqlite3 ganaderia.db ".headers on" ".mode csv" ".output paddocks.csv" "SELECT * FROM paddocks;"
    sqlite3 ganaderia.db ".headers on" ".mode csv" ".output supplies.csv" "SELECT * FROM supplies;"
    sqlite3 ganaderia.db ".headers on" ".mode csv" ".output supply_stocks.csv" "SELECT * FROM supply_stocks;"
    sqlite3 ganaderia.db ".headers on" ".mode csv" ".output health_events.csv" "SELECT * FROM health_events;"
    sqlite3 ganaderia.db ".headers on" ".mode csv" ".output dispatch_notes.csv" "SELECT * FROM dispatch_notes;"

PASO B: Carga en tablas de Staging en PostgreSQL y conversión con el Tenant Don Pedro:

    -- 1. Desactivar temporalmente RLS para la carga de datos masiva (o usar rol superuser)
    SET LOCAL app.current_tenant_id = '00000000-0000-0000-0000-000000000001';

    -- 2. Ejemplo de Inserción directa mapeando IDs de SQLite a UUID v5 o v4 deterministas:
    -- INSERT INTO paddocks (id, tenant_id, name, hectares, forage_type, status)
    -- SELECT
    --     uuid_generate_v5('00000000-0000-0000-0000-000000000001'::uuid, id),
    --     '00000000-0000-0000-0000-000000000001'::uuid,
    --     name, hectares, forage_type, status
    -- FROM staging_sqlite_paddocks;

PASO C: Prueba de Verificación de Seguridad RLS:
    -- Conectado como Tenant Don Pedro:
    SET LOCAL app.current_tenant_id = '00000000-0000-0000-0000-000000000001';
    SELECT count(*) FROM individual_animals; -- Retorna los animales de Don Pedro

    -- Cambiando a otro Tenant imaginario:
    SET LOCAL app.current_tenant_id = '11111111-1111-1111-1111-111111111111';
    SELECT count(*) FROM individual_animals; -- Retorna 0 (Aislamiento Total a nivel de motor DB)
*/
