// AgroStock Ganadero - Cola Offline-First (Outbox Pattern sobre IndexedDB)
import { request } from '../api.js';
import { showToast, escapeHtml } from './helpers.js';

const DB_NAME = 'agrostock_offline_db';
const DB_VERSION = 2;
const STORE_NAME = 'outbox';
const CACHE_STORE_NAME = 'api_cache';

function openDB() {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === 'undefined') {
      return reject(new Error('IndexedDB no disponible en este navegador'));
    }
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = (e) => {
      const db = e.target.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        const store = db.createObjectStore(STORE_NAME, { keyPath: 'id' });
        store.createIndex('createdAt', 'createdAt', { unique: false });
      }
      if (!db.objectStoreNames.contains(CACHE_STORE_NAME)) {
        db.createObjectStore(CACHE_STORE_NAME, { keyPath: 'endpoint' });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

export async function cacheApiResponse(endpoint, data) {
  if (!endpoint || data === undefined) return;
  try {
    const db = await openDB();
    await new Promise((resolve, reject) => {
      const tx = db.transaction(CACHE_STORE_NAME, 'readwrite');
      tx.objectStore(CACHE_STORE_NAME).put({
        endpoint,
        data,
        updatedAt: Date.now()
      });
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } catch (_) {
    // Silencioso: no bloquear lecturas si IndexedDB no está disponible
  }
}

export async function getCachedApiResponse(endpoint) {
  if (!endpoint) return null;
  try {
    const db = await openDB();
    const record = await new Promise((resolve, reject) => {
      const tx = db.transaction(CACHE_STORE_NAME, 'readonly');
      const req = tx.objectStore(CACHE_STORE_NAME).get(endpoint);
      req.onsuccess = () => resolve(req.result || null);
      req.onerror = () => reject(req.error);
    });
    return record ? record.data : null;
  } catch (_) {
    return null;
  }
}

function generateUuid() {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    const v = c === 'x' ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}

/**
 * Encola una mutación de manga/campo en IndexedDB con clave idempotente UUIDv4
 */
export async function enqueueMutation({ id, endpoint, method = 'POST', body, label = 'Operación de campo' }) {
  const itemBody = (body && typeof body === 'object' && !Array.isArray(body) && !body.event_date)
    ? { ...body, event_date: new Date().toISOString().slice(0, 10) }
    : body;

  const item = {
    id: id || generateUuid(),
    endpoint,
    method,
    body: itemBody,
    label,
    status: 'pending',
    clientTimestamp: new Date().toISOString(),
    createdAt: Date.now()
  };

  try {
    const db = await openDB();
    await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readwrite');
      tx.objectStore(STORE_NAME).put(item);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } catch (err) {
    // Fallback a localStorage si IndexedDB falla (ej. modo incógnito estricto)
    const fallback = JSON.parse(localStorage.getItem('agrostock_outbox_fallback') || '[]');
    fallback.push(item);
    localStorage.setItem('agrostock_outbox_fallback', JSON.stringify(fallback));
  }

  await updatePendingSyncBadge();

  // Intentar registrar Background Sync si el navegador lo soporta
  if ('serviceWorker' in navigator && 'SyncManager' in window) {
    try {
      const reg = await navigator.serviceWorker.ready;
      await reg.sync.register('agrostock-outbox-sync');
    } catch (_) {
      // Ignorar si el navegador no permite background sync
    }
  }

  return item;
}

export async function getAllMutations() {
  let items = [];
  try {
    const db = await openDB();
    items = await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readonly');
      const req = tx.objectStore(STORE_NAME).getAll();
      req.onsuccess = () => resolve(req.result || []);
      req.onerror = () => reject(req.error);
    });
  } catch (_) {
    items = JSON.parse(localStorage.getItem('agrostock_outbox_fallback') || '[]');
  }
  return items.sort((a, b) => a.createdAt - b.createdAt);
}

export async function getPendingMutations() {
  const all = await getAllMutations();
  return all.filter((item) => item.status !== 'failed');
}

export async function getFailedMutations() {
  const all = await getAllMutations();
  return all.filter((item) => item.status === 'failed');
}

async function putMutation(item) {
  try {
    const db = await openDB();
    await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readwrite');
      tx.objectStore(STORE_NAME).put(item);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } catch (_) {
    const fallback = JSON.parse(localStorage.getItem('agrostock_outbox_fallback') || '[]');
    const idx = fallback.findIndex((x) => x.id === item.id);
    if (idx >= 0) fallback[idx] = item;
    else fallback.push(item);
    localStorage.setItem('agrostock_outbox_fallback', JSON.stringify(fallback));
  }
}

export async function markMutationFailed(id, errorStatus, errorMessage) {
  const all = await getAllMutations();
  const target = all.find((x) => x.id === id);
  if (!target) return;
  await putMutation({
    ...target,
    status: 'failed',
    errorStatus,
    errorMessage: errorMessage || 'Error de validación en el servidor',
    failedAt: Date.now()
  });
}

export async function removeMutation(id) {
  try {
    const db = await openDB();
    await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readwrite');
      tx.objectStore(STORE_NAME).delete(id);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } catch (_) {
    const fallback = JSON.parse(localStorage.getItem('agrostock_outbox_fallback') || '[]');
    localStorage.setItem('agrostock_outbox_fallback', JSON.stringify(fallback.filter(x => x.id !== id)));
  }
}

export async function updatePendingSyncBadge() {
  const all = await getAllMutations();
  const pendingCount = all.filter((x) => x.status !== 'failed').length;
  const failedCount = all.filter((x) => x.status === 'failed').length;

  const badge = document.getElementById('offlinePendingBadge');
  if (badge) {
    if (pendingCount > 0) {
      badge.classList.remove('hidden');
      badge.innerHTML = `<span class="w-2 h-2 rounded-full bg-amber-400 animate-ping mr-1.5 inline-block"></span>${pendingCount} offline`;
    } else {
      badge.classList.add('hidden');
    }
  }

  const conflictBadge = document.getElementById('offlineConflictsBadge');
  if (conflictBadge) {
    if (failedCount > 0) {
      conflictBadge.classList.remove('hidden');
      conflictBadge.textContent = `⚠ ${failedCount} conflicto${failedCount > 1 ? 's' : ''}`;
    } else {
      conflictBadge.classList.add('hidden');
    }
  }

  return pendingCount;
}

let isSyncing = false;

/**
 * Sincroniza secuencialmente todas las mutaciones pendientes al detectar red
 */
export async function syncOfflineQueue(onSyncedCallback) {
  if (isSyncing || !navigator.onLine) return { synced: 0, remaining: 0 };
  const pending = await getPendingMutations();
  if (pending.length === 0) {
    await updatePendingSyncBadge();
    return { synced: 0, remaining: 0 };
  }

  isSyncing = true;
  let syncedCount = 0;

  try {
    for (const item of pending) {
      try {
        await request(item.endpoint, {
          method: item.method,
          body: JSON.stringify(item.body),
          headers: { 'X-Idempotency-Key': item.id }
        });
        await removeMutation(item.id);
        syncedCount++;
      } catch (err) {
        if (!err.status) {
          // Error de red real: detener sincronización y conservar cola intacta
          break;
        }
        // 401: sesión expirada; conservar en cola para reintentar luego de reautenticar
        if (err.status === 401) {
          showToast('Sesión expirada. Inicia sesión para sincronizar las operaciones pendientes.', 'warning');
          break;
        }
        // Error de negocio 4xx (distinto de 401): mover a bandeja de conflictos sin perder datos
        if (err.status >= 400 && err.status < 500) {
          await markMutationFailed(item.id, err.status, err.message);
          showToast(`"${item.label}" requiere revisión (${err.status}): movido a bandeja de conflictos`, 'error');
        } else {
          // Error 5xx: reintentar más tarde
          break;
        }
      }
    }
  } finally {
    isSyncing = false;
  }

  const remaining = await updatePendingSyncBadge();
  if (syncedCount > 0) {
    showToast(`Sincronizadas ${syncedCount} operaciones de manga pendientes`, 'success');
    if (typeof onSyncedCallback === 'function') {
      await onSyncedCallback();
    }
  }
  return { synced: syncedCount, remaining };
}

/**
 * Ejecuta una mutación online y, si hay caída de red, la persiste en IndexedDB automáticamente
 */
export async function executeWithOfflineFallback({ endpoint, method = 'POST', body, label }) {
  const idempotencyKey = generateUuid();
  const payload = (body && typeof body === 'object' && !Array.isArray(body) && !body.event_date)
    ? { ...body, event_date: new Date().toISOString().slice(0, 10) }
    : body;

  const sendOnline = async () => {
    return await request(endpoint, {
      method,
      body: JSON.stringify(payload),
      headers: { 'X-Idempotency-Key': idempotencyKey }
    });
  };

  if (!navigator.onLine) {
    await enqueueMutation({ id: idempotencyKey, endpoint, method, body: payload, label });
    return { offlineQueued: true };
  }

  try {
    const data = await sendOnline();
    return { offlineQueued: false, data };
  } catch (err) {
    if (!err.status) {
      await enqueueMutation({ id: idempotencyKey, endpoint, method, body: payload, label });
      return { offlineQueued: true };
    }
    throw err;
  }
}

/**
 * Reintenta una mutación en conflicto (opcionalmente con un payload JSON editado)
 */
export async function retryFailedMutation(id, onSyncedCallback) {
  const all = await getAllMutations();
  const target = all.find((x) => x.id === id);
  if (!target) return;

  const editor = document.getElementById(`conflictPayload-${id}`);
  let updatedBody = target.body;
  if (editor) {
    try {
      updatedBody = JSON.parse(editor.value);
    } catch (_) {
      showToast('El JSON editado no es válido. Corrige la sintaxis antes de reintentar.', 'error');
      return;
    }
  }

  await putMutation({
    ...target,
    body: updatedBody,
    status: 'pending',
    errorStatus: null,
    errorMessage: null,
    failedAt: null
  });

  await updatePendingSyncBadge();
  await syncOfflineQueue(onSyncedCallback);
  await renderOfflineConflictsModal();

  const remainingFailed = await getFailedMutations();
  if (remainingFailed.length === 0) {
    closeOfflineConflictsModal();
  }
}

export async function discardFailedMutation(id) {
  await removeMutation(id);
  await updatePendingSyncBadge();
  await renderOfflineConflictsModal();
  showToast('Operación descartada de la bandeja de conflictos', 'info');
}

export async function renderOfflineConflictsModal() {
  const listEl = document.getElementById('offlineConflictsList');
  if (!listEl) return;

  const failed = await getFailedMutations();
  if (failed.length === 0) {
    listEl.innerHTML = `
      <div class="text-center py-8 text-slate-400 text-sm font-semibold">
        No hay operaciones con conflictos pendientes.
      </div>
    `;
    return;
  }

  listEl.innerHTML = failed.map((item) => {
    const safeId = escapeHtml(item.id);
    const safeLabel = escapeHtml(item.label || 'Operación de campo');
    const safeEndpoint = escapeHtml(`${item.method || 'POST'} ${item.endpoint || ''}`);
    const safeErr = escapeHtml(item.errorMessage || 'Error de validación');
    const when = escapeHtml(item.clientTimestamp ? new Date(item.clientTimestamp).toLocaleString() : new Date(item.createdAt).toLocaleString());
    const payloadJson = escapeHtml(JSON.stringify(item.body || {}, null, 2));

    return `
      <div class="p-4 rounded-lg border border-rose-200 dark:border-rose-900/60 bg-rose-50/60 dark:bg-rose-950/20 space-y-3">
        <div class="flex flex-wrap items-start justify-between gap-2">
          <div>
            <div class="flex items-center gap-2">
              <span class="px-2 py-0.5 rounded-md text-[10px] font-black bg-rose-600 text-white">HTTP ${escapeHtml(String(item.errorStatus || 400))}</span>
              <h4 class="font-bold text-sm text-slate-900 dark:text-white">${safeLabel}</h4>
            </div>
            <p class="text-[11px] font-mono text-slate-500 dark:text-slate-400 mt-0.5">${safeEndpoint} • ${when}</p>
          </div>
          <div class="flex items-center gap-2">
            <button onclick="window.retryFailedMutation('${safeId}')" class="px-3 py-1.5 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-bold transition">
              ↻ Reintentar
            </button>
            <button onclick="window.discardFailedMutation('${safeId}')" class="px-3 py-1.5 rounded-xl bg-slate-200 dark:bg-slate-800 hover:bg-rose-600 hover:text-white text-slate-700 dark:text-slate-200 text-xs font-bold transition">
              Descartar
            </button>
          </div>
        </div>
        <div class="text-xs font-semibold text-rose-700 dark:text-rose-300 bg-white/80 dark:bg-slate-900/80 px-3 py-2 rounded-xl border border-rose-200/80 dark:border-rose-900/50">
          Motivo: ${safeErr}
        </div>
        <details class="text-xs">
          <summary class="cursor-pointer font-semibold text-slate-600 dark:text-slate-300 select-none">Editar datos enviados (JSON)</summary>
          <textarea id="conflictPayload-${safeId}" rows="5" class="mt-2 w-full font-mono text-[11px] p-2.5 rounded-md border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-slate-800 dark:text-slate-200">${payloadJson}</textarea>
        </details>
      </div>
    `;
  }).join('');
}

export async function openOfflineConflictsModal() {
  const modal = document.getElementById('offlineConflictsModal');
  if (!modal) return;
  await renderOfflineConflictsModal();
  modal.classList.remove('hidden');
}

export function closeOfflineConflictsModal() {
  const modal = document.getElementById('offlineConflictsModal');
  if (modal) modal.classList.add('hidden');
}
