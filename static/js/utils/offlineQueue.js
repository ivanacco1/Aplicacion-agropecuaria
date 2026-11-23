// AgroStock Ganadero - Cola Offline-First (Outbox Pattern sobre IndexedDB)
import { request } from '../api.js';
import { showToast } from './helpers.js';

const DB_NAME = 'agrostock_offline_db';
const DB_VERSION = 1;
const STORE_NAME = 'outbox';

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
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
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
export async function enqueueMutation({ endpoint, method = 'POST', body, label = 'Operación de campo' }) {
  const item = {
    id: generateUuid(),
    endpoint,
    method,
    body,
    label,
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

export async function getPendingMutations() {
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
  const pending = await getPendingMutations();
  const count = pending.length;
  const badge = document.getElementById('offlinePendingBadge');
  if (badge) {
    if (count > 0) {
      badge.classList.remove('hidden');
      badge.innerHTML = `<span class="w-2 h-2 rounded-full bg-amber-400 animate-ping mr-1.5 inline-block"></span>${count} offline`;
    } else {
      badge.classList.add('hidden');
    }
  }
  return count;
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
        // Error de negocio 4xx: descartar mutación inválida y alertar al usuario
        if (err.status >= 400 && err.status < 500) {
          await removeMutation(item.id);
          showToast(`No se pudo sincronizar "${item.label}": ${err.message}`, 'error');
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
  const sendOnline = async () => {
    return await request(endpoint, {
      method,
      body: JSON.stringify(body),
      headers: { 'X-Idempotency-Key': generateUuid() }
    });
  };

  if (!navigator.onLine) {
    await enqueueMutation({ endpoint, method, body, label });
    return { offlineQueued: true };
  }

  try {
    const data = await sendOnline();
    return { offlineQueued: false, data };
  } catch (err) {
    if (!err.status) {
      await enqueueMutation({ endpoint, method, body, label });
      return { offlineQueued: true };
    }
    throw err;
  }
}
