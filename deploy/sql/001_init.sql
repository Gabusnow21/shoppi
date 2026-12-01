-- ============================================
-- ESQUEMA INICIAL DE SHOPPI - PostgreSQL
-- Fuente canónica: docs/shoppi_db_schema.sql
-- Se aplica una sola vez al crear el volumen de PostgreSQL.
-- ============================================

-- ============================================
-- TABLA: usuarios
-- ============================================
CREATE TABLE usuarios (
    id              BIGSERIAL PRIMARY KEY,
    nombre          VARCHAR(100) NOT NULL,
    email           VARCHAR(150) UNIQUE NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    telefono        VARCHAR(20),
    created_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE usuarios IS 'Tabla de usuarios del sistema';
COMMENT ON COLUMN usuarios.id IS 'Identificador único del usuario';
COMMENT ON COLUMN usuarios.nombre IS 'Nombre completo del usuario';
COMMENT ON COLUMN usuarios.email IS 'Correo electrónico único';
COMMENT ON COLUMN usuarios.password_hash IS 'Contraseña hasheada con bcrypt';
COMMENT ON COLUMN usuarios.telefono IS 'Número de teléfono opcional';

-- ============================================
-- TABLA: productos
-- ============================================
CREATE TABLE productos (
    id              BIGSERIAL PRIMARY KEY,
    usuario_id      BIGINT NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    nombre          VARCHAR(150) NOT NULL,
    descripcion     TEXT,
    precio          DECIMAL(10,2) NOT NULL CHECK (precio >= 0),
    stock_actual    INTEGER DEFAULT 0 CHECK (stock_actual >= 0),
    stock_minimo    INTEGER DEFAULT 5,
    categoria       VARCHAR(100),
    imagen_url      VARCHAR(500),
    created_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE productos IS 'Catálogo de productos del comercio';
COMMENT ON COLUMN productos.usuario_id IS 'Propietario del producto';
COMMENT ON COLUMN productos.precio IS 'Precio de venta del producto';
COMMENT ON COLUMN productos.stock_actual IS 'Cantidad actual en inventario';
COMMENT ON COLUMN productos.stock_minimo IS 'Stock mínimo para alerta';
COMMENT ON COLUMN productos.imagen_url IS 'URL pública de Firebase Storage. Postgres solo guarda metadata.';

-- ============================================
-- TABLA: inventario
-- ============================================
CREATE TABLE inventario (
    id                  BIGSERIAL PRIMARY KEY,
    producto_id         BIGINT NOT NULL REFERENCES productos(id) ON DELETE CASCADE,
    tipo_movimiento     VARCHAR(20) NOT NULL CHECK (tipo_movimiento IN ('ENTRADA', 'SALIDA')),
    cantidad            INTEGER NOT NULL CHECK (cantidad > 0),
    fecha               TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    descripcion         TEXT
);

COMMENT ON TABLE inventario IS 'Historial de movimientos de inventario';
COMMENT ON COLUMN inventario.tipo_movimiento IS 'ENTRADA o SALIDA de mercadería';
COMMENT ON COLUMN inventario.cantidad IS 'Cantidad de unidades movidas';

-- ============================================
-- TABLA: clientes
-- ============================================
CREATE TABLE clientes (
    id              BIGSERIAL PRIMARY KEY,
    usuario_id      BIGINT NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    nombre          VARCHAR(150) NOT NULL,
    telefono        VARCHAR(20),
    email           VARCHAR(150),
    direccion       TEXT,
    created_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE clientes IS 'Clientes registrados del comercio';
COMMENT ON COLUMN clientes.usuario_id IS 'Propietario que registra al cliente';

-- ============================================
-- TABLA: ventas
-- ============================================
CREATE TABLE ventas (
    id              BIGSERIAL PRIMARY KEY,
    usuario_id      BIGINT NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    cliente_id      BIGINT REFERENCES clientes(id) ON DELETE SET NULL,
    fecha           TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    subtotal        DECIMAL(10,2) NOT NULL,
    impuestos       DECIMAL(10,2) DEFAULT 0.00,
    total           DECIMAL(10,2) NOT NULL,
    metodo_pago     VARCHAR(50) DEFAULT 'EFECTIVO',
    created_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE ventas IS 'Registro de ventas realizadas';
COMMENT ON COLUMN ventas.metodo_pago IS 'EFECTIVO, TARJETA, TRANSFERENCIA, etc.';

-- ============================================
-- TABLA: detalle_venta
-- ============================================
CREATE TABLE detalle_venta (
    id                  BIGSERIAL PRIMARY KEY,
    venta_id            BIGINT NOT NULL REFERENCES ventas(id) ON DELETE CASCADE,
    producto_id         BIGINT NOT NULL REFERENCES productos(id) ON DELETE RESTRICT,
    cantidad            INTEGER NOT NULL CHECK (cantidad > 0),
    precio_unitario     DECIMAL(10,2) NOT NULL,
    subtotal            DECIMAL(10,2) NOT NULL
);

COMMENT ON TABLE detalle_venta IS 'Detalle de productos en cada venta';

-- ============================================
-- TABLA: dispositivos_fcm (tokens push FCM por usuario/dispositivo)
-- Firebase auxiliar: solo ruteo de push, no datos de negocio
-- ============================================
CREATE TABLE dispositivos_fcm (
    id              BIGSERIAL PRIMARY KEY,
    usuario_id      BIGINT NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    fcm_token       VARCHAR(255) UNIQUE NOT NULL,
    device_id       VARCHAR(100),
    plataforma      VARCHAR(20) DEFAULT 'ANDROID',
    updated_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_dispositivos_usuario ON dispositivos_fcm(usuario_id);

COMMENT ON TABLE dispositivos_fcm IS 'Tokens FCM para push (ventas, stock, sync). Firebase auxiliar.';
COMMENT ON COLUMN dispositivos_fcm.usuario_id IS 'Propietario del token';
COMMENT ON COLUMN dispositivos_fcm.fcm_token IS 'Token de registro FCM del dispositivo';
COMMENT ON COLUMN dispositivos_fcm.device_id IS 'Identificador estable del dispositivo (opcional)';
COMMENT ON COLUMN dispositivos_fcm.plataforma IS 'ANDROID (único soportado por ahora)';
