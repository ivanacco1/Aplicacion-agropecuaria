// AgroStock Ganadero - Cliente Centralizado de API REST (Spring Boot Backend)

/**
 * Cliente HTTP base con manejo estandarizado de cabeceras, JSON y errores
 * @param {string} endpoint 
 * @param {RequestInit} [options={}] 
 * @returns {Promise<any>}
 */
export async function request(endpoint, options = {}) {
  const activeRole = localStorage.getItem('agrostock_active_role') || 'OWNER';
  const activeTenant = localStorage.getItem('agrostock_active_tenant') || '00000000-0000-0000-0000-000000000001';
  const activeToken = localStorage.getItem('agrostock_token');

  const defaultHeaders = {
    'Accept': 'application/json',
    'X-Dev-Role': activeRole,
    'X-Tenant-ID': activeTenant
  };

  if (activeToken) {
    defaultHeaders['Authorization'] = `Bearer ${activeToken}`;
  }

  if (options.body && !(options.body instanceof FormData)) {
    defaultHeaders['Content-Type'] = 'application/json';
  }

  const config = {
    ...options,
    headers: {
      ...defaultHeaders,
      ...options.headers
    }
  };

  const response = await fetch(endpoint, config);

  if (!response.ok) {
    if (response.status === 401 && !endpoint.includes('/api/auth/login')) {
      window.dispatchEvent(new CustomEvent('agrostock:auth_expired'));
    }
    let errorDetail = `Error HTTP ${response.status}: ${response.statusText}`;
    try {
      const errorJson = await response.json();
      if (errorJson && (errorJson.message || errorJson.error)) {
        errorDetail = errorJson.message || errorJson.error;
      }
    } catch (_) {
      // Si la respuesta no es JSON, se conserva el mensaje de statusText
    }
    const err = new Error(errorDetail);
    err.status = response.status;
    err.response = response;
    throw err;
  }

  if (response.status === 204) return null;

  const contentType = response.headers.get('content-type');
  if (contentType && contentType.includes('application/json')) {
    return await response.json();
  }
  return await response.text();
}

// ==================== DASHBOARD & MÉTRICAS ====================
export const dashboardApi = {
  getSummary: () => request('/api/summary'),
  getHistory: () => request('/api/history')
};

// ==================== LOTES DE HACIENDA ====================
export const batchesApi = {
  getAll: () => request('/api/batches'),
  create: (data) => request('/api/batches', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  update: (id, data) => request(`/api/batches/${encodeURIComponent(id)}`, {
    method: 'PUT',
    body: JSON.stringify(data)
  }),
  delete: (id) => request(`/api/batches/${encodeURIComponent(id)}`, {
    method: 'DELETE'
  }),
  quickCounter: (batchId, delta, reason) => request('/api/batches/quick-counter', {
    method: 'POST',
    body: JSON.stringify({ batch_id: batchId, delta, reason })
  }),
  move: (movementData) => request('/api/batches/move', {
    method: 'POST',
    body: JSON.stringify(movementData)
  }),
  collectiveWeigh: (batchId, weighData) => request(`/api/batches/${encodeURIComponent(batchId)}/collective-weigh`, {
    method: 'POST',
    body: JSON.stringify(weighData)
  })
};

// ==================== POTREROS ====================
export const paddocksApi = {
  getAll: () => request('/api/paddocks'),
  create: (data) => request('/api/paddocks', {
    method: 'POST',
    body: JSON.stringify(data)
  })
};

// ==================== CATEGORÍAS ====================
export const categoriesApi = {
  getAll: () => request('/api/categories')
};

// ==================== INSUMOS Y BODEGAS ====================
export const suppliesApi = {
  getWarehouses: () => request('/api/warehouses'),
  getAll: () => request('/api/supplies'),
  recordMovement: (data) => request('/api/supplies/movement', {
    method: 'POST',
    body: JSON.stringify(data)
  })
};

// ==================== SANIDAD Y TRATAMIENTOS ====================
export const healthApi = {
  getAll: () => request('/api/health-events'),
  recordEvent: (data) => request('/api/health-events', {
    method: 'POST',
    body: JSON.stringify(data)
  })
};

// ==================== PLAN SANITARIO PREVENTIVO ====================
export const healthScheduleApi = {
  getAll: (status = null) => request(status && status !== 'all' ? `/api/health-schedule?status=${encodeURIComponent(status)}` : '/api/health-schedule'),
  getAlerts: () => request('/api/health-schedule/alerts'),
  create: (data) => request('/api/health-schedule', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  update: (id, data) => request(`/api/health-schedule/${encodeURIComponent(id)}`, {
    method: 'PUT',
    body: JSON.stringify(data)
  }),
  complete: (id, payload = {}) => request(`/api/health-schedule/${encodeURIComponent(id)}/complete`, {
    method: 'POST',
    body: JSON.stringify(payload)
  }),
  delete: (id) => request(`/api/health-schedule/${encodeURIComponent(id)}`, {
    method: 'DELETE'
  })
};

// ==================== ANIMALES Y TRAZABILIDAD (CARAVANAS) ====================
export const animalsApi = {
  getAll: () => request('/api/animals'),
  getByIdOrTag: (idOrTag) => request(`/api/animals/${encodeURIComponent(idOrTag)}`),
  create: (data) => request('/api/animals', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  updateStatus: (animalId, statusData) => request(`/api/animals/${encodeURIComponent(animalId)}/status`, {
    method: 'PUT',
    body: JSON.stringify(statusData)
  }),
  recordWeighing: (animalId, weighData) => request(`/api/animals/${encodeURIComponent(animalId)}/weigh`, {
    method: 'POST',
    body: JSON.stringify(weighData)
  }),
  recordTreatment: (animalId, treatmentData) => request(`/api/animals/${encodeURIComponent(animalId)}/treatments`, {
    method: 'POST',
    body: JSON.stringify(treatmentData)
  }),
  bulkDelete: (animalIds, deductFromBatch = false) => request('/api/animals/bulk-delete', {
    method: 'POST',
    body: JSON.stringify({
      animal_ids: animalIds,
      deduct_from_batch: deductFromBatch
    })
  })
};

// ==================== GUÍAS DE CARGA Y REMITOS ====================
export const dispatchesApi = {
  getAll: () => request('/api/dispatches'),
  getByIdOrNumber: (idOrNumber) => request(`/api/dispatches/${encodeURIComponent(idOrNumber)}`),
  create: (data) => request('/api/dispatches', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  checkWithdrawal: (batchId, animalIds = []) => {
    const params = new URLSearchParams();
    if (Array.isArray(animalIds) && animalIds.length > 0) {
      animalIds.forEach(id => params.append('animal_ids', id));
    }
    const qs = params.toString();
    return request(`/api/dispatches/check-withdrawal/${encodeURIComponent(batchId)}${qs ? '?' + qs : ''}`);
  }
};

// ==================== INTELIGENCIA Y PROYECCIONES ====================
export const intelligenceApi = {
  getSlaughterProjections: () => request('/api/intelligence/slaughter-projections'),
  getRotationAdvice: () => request('/api/intelligence/rotation-advice')
};

// ==================== FINANZAS Y MERCADOS ====================
export const economicsApi = {
  getSummary: (shrinkagePct = null) => request(
    shrinkagePct != null ? `/api/economics/summary?shrinkagePct=${encodeURIComponent(shrinkagePct)}` : '/api/economics/summary'
  ),
  getMarketPrices: () => request('/api/economics/market-prices'),
  updateMarketPrice: (categoryName, pricePerKg) => request(`/api/economics/market-prices/${encodeURIComponent(categoryName)}`, {
    method: 'PUT',
    body: JSON.stringify({ price_per_kg: pricePerKg })
  }),
  getBatchMargins: (shrinkagePct = null) => request(
    shrinkagePct != null ? `/api/economics/batch-margins?shrinkagePct=${encodeURIComponent(shrinkagePct)}` : '/api/economics/batch-margins'
  ),
  getExpenses: (batchId = null) => request(batchId ? `/api/economics/expenses?batchId=${encodeURIComponent(batchId)}` : '/api/economics/expenses'),
  createExpense: (data) => request('/api/economics/expenses', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  deleteExpense: (id) => request(`/api/economics/expenses/${encodeURIComponent(id)}`, {
    method: 'DELETE'
  })
};

// ==================== AUTENTICACIÓN Y SESIÓN ====================
export const authApi = {
  login: (credentials) => request('/api/auth/login', {
    method: 'POST',
    body: JSON.stringify(credentials)
  }),
  refreshToken: () => request('/api/auth/refresh', {
    method: 'POST'
  }),
  logout: () => request('/api/auth/logout', {
    method: 'POST'
  }),
  getCurrentUser: () => request('/api/auth/me')
};

// ==================== GESTIÓN DE USUARIOS Y ROLES (RBAC) ====================
export const usersApi = {
  list: () => request('/api/users'),
  create: (userData) => request('/api/users', {
    method: 'POST',
    body: JSON.stringify(userData)
  }),
  toggleStatus: (id) => request(`/api/users/${encodeURIComponent(id)}/toggle-status`, {
    method: 'PATCH'
  }),
  delete: (id) => request(`/api/users/${encodeURIComponent(id)}`, {
    method: 'DELETE'
  })
};

// ==================== REPORTES Y COPIAS DE SEGURIDAD ====================
export const reportsApi = {
  stockCsvUrl: '/api/reports/stock-csv',
  backupDownloadUrl: '/api/backup'
};

// Objeto de fachada global de API
export const api = {
  dashboard: dashboardApi,
  batches: batchesApi,
  paddocks: paddocksApi,
  categories: categoriesApi,
  supplies: suppliesApi,
  health: healthApi,
  healthSchedule: healthScheduleApi,
  animals: animalsApi,
  dispatches: dispatchesApi,
  intelligence: intelligenceApi,
  economics: economicsApi,
  auth: authApi,
  users: usersApi,
  reports: reportsApi
};

export default api;
