-- ============================================================================
-- AGROSTOCK GANADERO - SCRIPT DE MIGRACIÓN A POSTGRESQL (ESTANCIA ÚNICA)
-- Versión de Motor Soportada: PostgreSQL 14 / 15 / 16 / 17
-- ============================================================================

BEGIN;

-- 1. EXTENSIONES CRIPTOGRÁFICAS Y DE IDENTIFICADORES ÚNICOS
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ============================================================================
-- 2. TABLAS NÚCLEO DE SEGURIDAD (USUARIOS Y SESIONES)
-- ============================================================================

-- Tabla de Usuarios con Roles RBAC
CREATE TABLE IF NOT EXISTS users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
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
-- 3. TABLAS OPERATIVAS Y DE NEGOCIO (ESTANCIA ÚNICA)
-- ============================================================================

-- Potreros / Cuarteles de Pastoreo
CREATE TABLE IF NOT EXISTS paddocks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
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
    name VARCHAR(100) NOT NULL,
    location VARCHAR(150),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Categorías Ganaderas (Ternero, Novillito, Vaca de Cría, etc.)
CREATE TABLE IF NOT EXISTS livestock_categories (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(100) NOT NULL UNIQUE,
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Lotes de Hacienda (Rodeos Colectivos)
CREATE TABLE IF NOT EXISTS livestock_batches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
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
    name VARCHAR(150) NOT NULL UNIQUE,
    type VARCHAR(50) NOT NULL,              -- 'veterinario', 'alimento', 'agroquimico'
    unit_of_measure VARCHAR(30) NOT NULL,   -- 'dosis', 'ml', 'kg', 'bolsa'
    withdrawal_days INTEGER DEFAULT 0,      -- Tiempo de carencia en carne/leche
    unit_cost NUMERIC(12, 2) DEFAULT 0.0,   -- Costo por unidad de medida
    min_stock_alert NUMERIC(10, 2) DEFAULT 0.0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Stock de Insumos por Depósito
CREATE TABLE IF NOT EXISTS supply_stocks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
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
    tag_number VARCHAR(50) NOT NULL UNIQUE,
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
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Historial Clínico y de Pesaje Individual
CREATE TABLE IF NOT EXISTS animal_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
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
    dispatch_number VARCHAR(50) NOT NULL UNIQUE,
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
    created_at TIMESTAMPTZ DEFAULT clock_timestamp()
);

-- Caravanas Individuales Embarcadas por Remito de Despacho
CREATE TABLE IF NOT EXISTS dispatch_note_animals (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    dispatch_note_id UUID NOT NULL REFERENCES dispatch_notes(id) ON DELETE CASCADE,
    animal_id UUID NOT NULL REFERENCES individual_animals(id),
    tag_number VARCHAR(50) NOT NULL,
    weight_kg NUMERIC(8, 2),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_dispatch_animal UNIQUE (dispatch_note_id, animal_id)
);

-- Servicios / Entores y Raspaje Venéreo de Toros
CREATE TABLE IF NOT EXISTS breeding_seasons (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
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
    breeding_season_id UUID NOT NULL REFERENCES breeding_seasons(id) ON DELETE CASCADE,
    animal_id UUID NOT NULL REFERENCES individual_animals(id) ON DELETE CASCADE,
    tag_number VARCHAR(50) NOT NULL,
    CONSTRAINT uq_season_bull UNIQUE (breeding_season_id, animal_id)
);

-- Tactos / Ecografías (Cabeza, Cuerpo, Cola, Vacía)
CREATE TABLE IF NOT EXISTS pregnancy_checks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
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
    category_name VARCHAR(100) NOT NULL UNIQUE,
    price_per_kg NUMERIC(10, 2) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- Compras de Hacienda / Reposición
CREATE TABLE IF NOT EXISTS livestock_purchases (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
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

-- Costos Fijos y Estructura de la Estancia
CREATE TABLE IF NOT EXISTS fixed_operating_costs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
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
-- 4. ÍNDICES DE RENDIMIENTO
-- ============================================================================

CREATE INDEX IF NOT EXISTS idx_users_email ON users(email);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user ON refresh_tokens(user_id);

CREATE INDEX IF NOT EXISTS idx_movements_date ON livestock_movements(movement_date DESC);
CREATE INDEX IF NOT EXISTS idx_health_events_date ON health_events(applied_date DESC);
CREATE INDEX IF NOT EXISTS idx_sanitary_campaigns_date ON sanitary_campaigns(scheduled_date ASC);
CREATE INDEX IF NOT EXISTS idx_animals_tag ON individual_animals(tag_number);
CREATE INDEX IF NOT EXISTS idx_animals_status ON individual_animals(status);
CREATE INDEX IF NOT EXISTS idx_animal_events_animal ON animal_events(animal_id);
CREATE INDEX IF NOT EXISTS idx_dispatches_date ON dispatch_notes(dispatch_date DESC);
CREATE INDEX IF NOT EXISTS idx_dispatch_note_animals_note ON dispatch_note_animals(dispatch_note_id);
CREATE INDEX IF NOT EXISTS idx_breeding_seasons_date ON breeding_seasons(start_date DESC);
CREATE INDEX IF NOT EXISTS idx_breeding_season_bulls_season ON breeding_season_bulls(breeding_season_id);
CREATE INDEX IF NOT EXISTS idx_pregnancy_checks_date ON pregnancy_checks(check_date DESC);
CREATE INDEX IF NOT EXISTS idx_livestock_purchases_date ON livestock_purchases(purchase_date DESC);
CREATE INDEX IF NOT EXISTS idx_sale_settlements_date ON sale_settlements(settlement_date DESC);
CREATE INDEX IF NOT EXISTS idx_fixed_operating_costs_date ON fixed_operating_costs(cost_date DESC);
CREATE INDEX IF NOT EXISTS idx_rainfall_records_date ON rainfall_records(record_date DESC);
CREATE INDEX IF NOT EXISTS idx_paddock_infrastructure_paddock ON paddock_infrastructure(paddock_id);

-- Tabla de idempotencia HTTP
CREATE TABLE IF NOT EXISTS idempotency_keys (
    idempotency_key VARCHAR(128) NOT NULL,
    method VARCHAR(16) NOT NULL,
    path VARCHAR(255) NOT NULL,
    status_code INTEGER NOT NULL,
    response_body TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (idempotency_key, method, path)
);

COMMIT;
