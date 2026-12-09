CREATE TABLE users (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  email text NOT NULL UNIQUE,
  password_hash text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE companies (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  name text NOT NULL CHECK (length(trim(name)) BETWEEN 2 AND 80),
  owner_user_id uuid NOT NULL REFERENCES users(id),
  reputation smallint NOT NULL DEFAULT 50 CHECK (reputation BETWEEN 0 AND 100),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE company_members (
  company_id uuid NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  role text NOT NULL CHECK (role IN ('owner', 'manager', 'dispatcher', 'viewer')),
  joined_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (company_id, user_id)
);

CREATE TABLE cities (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  code text NOT NULL UNIQUE,
  name text NOT NULL,
  country_code char(2) NOT NULL,
  population integer NOT NULL DEFAULT 0 CHECK (population >= 0),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE branches (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL REFERENCES companies(id),
  city_id uuid NOT NULL REFERENCES cities(id),
  name text NOT NULL,
  opened_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (company_id, city_id),
  UNIQUE (id, company_id)
);

CREATE TABLE business_units (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  branch_id uuid NOT NULL REFERENCES branches(id) ON DELETE CASCADE,
  kind text NOT NULL CHECK (kind IN ('freight', 'taxi', 'public_transport', 'courier', 'passenger', 'warehouse', 'rail')),
  name text NOT NULL,
  status text NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'paused', 'closed')),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE vehicles (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  branch_id uuid NOT NULL,
  model text NOT NULL,
  capacity_kg integer NOT NULL CHECK (capacity_kg > 0),
  condition numeric(5,2) NOT NULL DEFAULT 100 CHECK (condition BETWEEN 0 AND 100),
  status text NOT NULL DEFAULT 'available' CHECK (status IN ('available', 'assigned', 'in_trip', 'maintenance', 'inactive')),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (id, company_id),
  FOREIGN KEY (branch_id, company_id) REFERENCES branches(id, company_id)
);

CREATE TABLE employees (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  branch_id uuid NOT NULL,
  full_name text NOT NULL,
  role text NOT NULL CHECK (role IN ('driver', 'dispatcher', 'mechanic', 'manager', 'courier')),
  skill smallint NOT NULL DEFAULT 50 CHECK (skill BETWEEN 0 AND 100),
  fatigue numeric(5,2) NOT NULL DEFAULT 0 CHECK (fatigue BETWEEN 0 AND 100),
  status text NOT NULL DEFAULT 'available' CHECK (status IN ('available', 'assigned', 'working', 'resting', 'inactive')),
  salary_minor bigint NOT NULL DEFAULT 0 CHECK (salary_minor >= 0),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (id, company_id),
  FOREIGN KEY (branch_id, company_id) REFERENCES branches(id, company_id)
);

CREATE TABLE routes (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  origin_city_id uuid NOT NULL REFERENCES cities(id),
  destination_city_id uuid NOT NULL REFERENCES cities(id),
  distance_km integer NOT NULL CHECK (distance_km > 0),
  estimated_minutes integer NOT NULL CHECK (estimated_minutes > 0),
  active boolean NOT NULL DEFAULT true,
  CHECK (origin_city_id <> destination_city_id),
  UNIQUE (origin_city_id, destination_city_id)
);

CREATE TABLE contracts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  origin_city_id uuid NOT NULL REFERENCES cities(id),
  destination_city_id uuid NOT NULL REFERENCES cities(id),
  created_by_company_id uuid REFERENCES companies(id),
  accepted_by_company_id uuid REFERENCES companies(id),
  cargo_type text NOT NULL,
  cargo_weight_kg integer NOT NULL CHECK (cargo_weight_kg > 0),
  reward_minor bigint NOT NULL CHECK (reward_minor >= 0),
  deadline_at timestamptz NOT NULL,
  status text NOT NULL DEFAULT 'available' CHECK (status IN ('available', 'accepted', 'in_transit', 'completed', 'failed', 'expired', 'cancelled')),
  accepted_at timestamptz,
  completed_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK (origin_city_id <> destination_city_id)
);

CREATE INDEX contracts_market_idx ON contracts (status, deadline_at)
  WHERE status = 'available';
CREATE INDEX contracts_company_idx ON contracts (accepted_by_company_id, status);

CREATE TABLE trips (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  contract_id uuid NOT NULL UNIQUE REFERENCES contracts(id),
  company_id uuid NOT NULL REFERENCES companies(id),
  vehicle_id uuid NOT NULL REFERENCES vehicles(id),
  driver_id uuid NOT NULL REFERENCES employees(id),
  status text NOT NULL DEFAULT 'in_transit' CHECK (status IN ('in_transit', 'completed', 'failed', 'cancelled')),
  distance_total_km integer NOT NULL CHECK (distance_total_km > 0),
  distance_remaining_km integer NOT NULL CHECK (distance_remaining_km >= 0),
  started_at timestamptz NOT NULL DEFAULT now(),
  eta_at timestamptz NOT NULL,
  completed_at timestamptz,
  FOREIGN KEY (vehicle_id, company_id) REFERENCES vehicles(id, company_id),
  FOREIGN KEY (driver_id, company_id) REFERENCES employees(id, company_id)
);

CREATE INDEX trips_company_status_idx ON trips (company_id, status);

CREATE TABLE ledger_entries (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL REFERENCES companies(id),
  amount_minor bigint NOT NULL CHECK (amount_minor <> 0),
  entry_type text NOT NULL,
  reference_type text,
  reference_id uuid,
  idempotency_key text NOT NULL,
  occurred_at timestamptz NOT NULL DEFAULT now(),
  metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
  UNIQUE (company_id, idempotency_key)
);

CREATE INDEX ledger_company_time_idx ON ledger_entries (company_id, occurred_at DESC);

CREATE TABLE world_state (
  id smallint PRIMARY KEY DEFAULT 1 CHECK (id = 1),
  last_processed_at timestamptz NOT NULL DEFAULT now(),
  game_minutes_per_real_minute numeric(8,3) NOT NULL DEFAULT 10
    CHECK (game_minutes_per_real_minute > 0),
  updated_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO world_state (id) VALUES (1) ON CONFLICT (id) DO NOTHING;

-- Keep all game tables private until explicit server-side access policies exist.
ALTER TABLE users ENABLE ROW LEVEL SECURITY;
ALTER TABLE companies ENABLE ROW LEVEL SECURITY;
ALTER TABLE company_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE cities ENABLE ROW LEVEL SECURITY;
ALTER TABLE branches ENABLE ROW LEVEL SECURITY;
ALTER TABLE business_units ENABLE ROW LEVEL SECURITY;
ALTER TABLE vehicles ENABLE ROW LEVEL SECURITY;
ALTER TABLE employees ENABLE ROW LEVEL SECURITY;
ALTER TABLE routes ENABLE ROW LEVEL SECURITY;
ALTER TABLE contracts ENABLE ROW LEVEL SECURITY;
ALTER TABLE trips ENABLE ROW LEVEL SECURITY;
ALTER TABLE ledger_entries ENABLE ROW LEVEL SECURITY;
ALTER TABLE world_state ENABLE ROW LEVEL SECURITY;
