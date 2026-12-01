// AgroStock Ganadero - Cliente Centralizado de API REST (Spring Boot Backend)
import { cacheApiResponse, getCachedApiResponse } from './utils/offlineQueue.js';

let inFlightRefresh = null;

async function tryRefreshAccessToken() {
  if (!inFlightRefresh) {
    inFlightRefresh = (async () => {
      try {
        const res = await fetch('/api/auth/refresh', {
          method: 'POST',
          headers: { 'Accept': 'application/json' },
          credentials: 'same-origin'
        });
        if (!res.ok) return null;
        const data = await res.json();
        if (data && data.accessToken) {
          localStorage.setItem('agrostock_token', data.accessToken);
          return data.accessToken;
        }
        return null;
      } catch (_) {
        return null;
      } finally {
        inFlightRefresh = null;
      }
    })();
  }
  return inFlightRefresh;
}

/**
 * Cliente HTTP base con manejo estandarizado de cabeceras, JSON, renovación JWT y errores
 * @param {string} endpoint 
 * @param {RequestInit} [options={}] 
 * @returns {Promise<any>}
 */
export async function request(endpoint, options = {}, _retried = false) {
  const activeRole = localStorage.getItem('agrostock_active_role') || 'OWNER';
  const activeToken = localStorage.getItem('agrostock_token');

  const defaultHeaders = {
    'Accept': 'application/json',
    'X-Dev-Role': activeRole
  };

  if (activeToken) {
    defaultHeaders['Authorization'] = `Bearer ${activeToken}`;
  }

  if (options.body && !(options.body instanceof FormData)) {
    defaultHeaders['Content-Type'] = 'application/json';
  }

  const config = {
    ...options,
    credentials: options.credentials || 'same-origin',
    headers: {
      ...defaultHeaders,
      ...options.headers
    }
  };

  const isGet = !config.method || config.method.toUpperCase() === 'GET';
  const isCacheableGet = isGet && !endpoint.startsWith('/api/auth/') && !endpoint.startsWith('/api/backup');

  let response;
  try {
    response = await fetch(endpoint, config);
  } catch (networkErr) {
    if (isCacheableGet) {
      const cached = await getCachedApiResponse(endpoint);
      if (cached !== null) {
        return cached;
      }
    }
    throw networkErr;
  }

  if (response.status === 401
      && !_retried
      && !endpoint.includes('/api/auth/login')
      && !endpoint.includes('/api/auth/refresh')) {
    const newToken = await tryRefreshAccessToken();
    if (newToken) {
      return request(endpoint, options, true);
    }
  }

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
    const jsonData = await response.json();
    if (isCacheableGet) {
      cacheApiResponse(endpoint, jsonData);
    }
    return jsonData;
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
  }),
  wean: (batchId, data) => request(`/api/batches/${encodeURIComponent(batchId)}/wean`, {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  reclassify: (batchId, data) => request(`/api/batches/${encodeURIComponent(batchId)}/reclassify`, {
    method: 'POST',
    body: JSON.stringify(data)
  })
};

// ==================== POTREROS ====================
export const paddocksApi = {
  getAll: () => request('/api/paddocks'),
  create: (data) => request('/api/paddocks', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  update: (id, data) => request(`/api/paddocks/${encodeURIComponent(id)}`, {
    method: 'PUT',
    body: JSON.stringify(data)
  }),
  updateGeometry: (id, geometryGeojson) => request(`/api/paddocks/${encodeURIComponent(id)}/geometry`, {
    method: 'PUT',
    body: JSON.stringify({ geometry_geojson: geometryGeojson })
  })
};

// ==================== PLUVIOMETRÍA E INFRAESTRUCTURA DE CAMPO ====================
export const fieldOpsApi = {
  getRainfall: () => request('/api/rainfall'),
  createRainfall: (data) => request('/api/rainfall', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  deleteRainfall: (id) => request(`/api/rainfall/${encodeURIComponent(id)}`, {
    method: 'DELETE'
  }),
  getInfrastructure: (paddockId = null) => request(paddockId ? `/api/infrastructure?paddockId=${encodeURIComponent(paddockId)}` : '/api/infrastructure'),
  createInfrastructure: (data) => request('/api/infrastructure', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  updateInfrastructure: (id, payload) => request(`/api/infrastructure/${encodeURIComponent(id)}`, {
    method: 'PUT',
    body: JSON.stringify(payload)
  }),
  deleteInfrastructure: (id) => request(`/api/infrastructure/${encodeURIComponent(id)}`, {
    method: 'DELETE'
  })
};

// ==================== CATEGORÍAS ====================
export const categoriesApi = {
  getAll: () => request('/api/categories'),
  create: (data) => request('/api/categories', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  update: (id, data) => request(`/api/categories/${encodeURIComponent(id)}`, {
    method: 'PUT',
    body: JSON.stringify(data)
  }),
  delete: (id) => request(`/api/categories/${encodeURIComponent(id)}`, {
    method: 'DELETE'
  })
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
  getAll: (params = {}) => {
    const qs = new URLSearchParams();
    if (params.q) qs.set('q', params.q);
    if (params.category_id) qs.set('category_id', params.category_id);
    if (params.paddock_id) qs.set('paddock_id', params.paddock_id);
    if (params.page !== undefined && params.page !== null) qs.set('page', String(params.page));
    if (params.size !== undefined && params.size !== null) qs.set('size', String(params.size));
    const query = qs.toString();
    return request(query ? `/api/animals?${query}` : '/api/animals');
  },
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

// ==================== REPRODUCCIÓN Y CRÍA ====================
export const reproductionApi = {
  getSeasons: () => request('/api/reproduction/seasons'),
  createSeason: (data) => request('/api/reproduction/seasons', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  updateVenerealStatus: (id, payload) => request(`/api/reproduction/seasons/${encodeURIComponent(id)}/venereal-status`, {
    method: 'PUT',
    body: JSON.stringify(payload)
  }),
  getPregnancyChecks: () => request('/api/reproduction/pregnancy-checks'),
  recordPregnancyCheck: (data) => request('/api/reproduction/pregnancy-checks', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  getMetrics: () => request('/api/reproduction/metrics')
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
  }),
  getProductionResult: (params = {}) => {
    const qs = new URLSearchParams();
    if (params.from) qs.append('from', params.from);
    if (params.to) qs.append('to', params.to);
    if (params.initialInventoryKg != null && params.initialInventoryKg !== '') qs.append('initialInventoryKg', params.initialInventoryKg);
    const s = qs.toString();
    return request(`/api/economics/production-result${s ? '?' + s : ''}`);
  },
  getPurchases: () => request('/api/economics/purchases'),
  createPurchase: (data) => request('/api/economics/purchases', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  deletePurchase: (id) => request(`/api/economics/purchases/${encodeURIComponent(id)}`, {
    method: 'DELETE'
  }),
  getSettlements: () => request('/api/economics/settlements'),
  createSettlement: (data) => request('/api/economics/settlements', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  deleteSettlement: (id) => request(`/api/economics/settlements/${encodeURIComponent(id)}`, {
    method: 'DELETE'
  }),
  getFixedCosts: () => request('/api/economics/fixed-costs'),
  createFixedCost: (data) => request('/api/economics/fixed-costs', {
    method: 'POST',
    body: JSON.stringify(data)
  }),
  deleteFixedCost: (id) => request(`/api/economics/fixed-costs/${encodeURIComponent(id)}`, {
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
  fieldOps: fieldOpsApi,
  categories: categoriesApi,
  supplies: suppliesApi,
  health: healthApi,
  healthSchedule: healthScheduleApi,
  animals: animalsApi,
  dispatches: dispatchesApi,
  reproduction: reproductionApi,
  intelligence: intelligenceApi,
  economics: economicsApi,
  auth: authApi,
  users: usersApi,
  reports: reportsApi
};

export default api;
