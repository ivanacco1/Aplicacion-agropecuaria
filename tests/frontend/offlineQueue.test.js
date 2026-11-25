import 'fake-indexeddb/auto';
import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../static/js/api.js', () => ({
  request: vi.fn()
}));

vi.mock('../../static/js/utils/helpers.js', () => ({
  showToast: vi.fn(),
  escapeHtml: (str) => String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}));

import { request } from '../../static/js/api.js';
import {
  enqueueMutation,
  getAllMutations,
  getPendingMutations,
  getFailedMutations,
  syncOfflineQueue,
  retryFailedMutation,
  discardFailedMutation,
  updatePendingSyncBadge
} from '../../static/js/utils/offlineQueue.js';

async function clearAllOutbox() {
  const all = await getAllMutations();
  for (const item of all) {
    await discardFailedMutation(item.id);
  }
}

describe('offlineQueue.js', () => {
  beforeEach(async () => {
    document.body.innerHTML = `
      <button id="offlinePendingBadge" class="hidden"></button>
      <button id="offlineConflictsBadge" class="hidden"></button>
      <div id="offlineConflictsModal" class="hidden">
        <div id="offlineConflictsList"></div>
      </div>
    `;
    localStorage.clear();
    vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(true);
    await clearAllOutbox();
    vi.clearAllMocks();
  });

  it('encola mutaciones como pending y actualiza el badge', async () => {
    await enqueueMutation({
      id: 'key-1',
      endpoint: '/api/batches/quick-counter',
      method: 'POST',
      body: { batch_id: 'b-1', delta: 3 },
      label: 'Conteo de manga'
    });

    const pending = await getPendingMutations();
    expect(pending).toHaveLength(1);
    expect(pending[0].status).toBe('pending');
    expect(pending[0].clientTimestamp).toBeTruthy();

    const count = await updatePendingSyncBadge();
    expect(count).toBe(1);
    expect(document.getElementById('offlinePendingBadge').classList.contains('hidden')).toBe(false);
  });

  it('mueve mutaciones rechazadas con 4xx (ej. 422) a la bandeja de conflictos sin borrarlas', async () => {
    await enqueueMutation({
      id: 'key-422',
      endpoint: '/api/dispatches',
      method: 'POST',
      body: { batch_id: 'b-1' },
      label: 'Guía a frigorífico'
    });

    const err422 = new Error('Lote con carencia sanitaria activa');
    err422.status = 422;
    request.mockRejectedValueOnce(err422);

    const res = await syncOfflineQueue();
    expect(res.synced).toBe(0);

    const pending = await getPendingMutations();
    const failed = await getFailedMutations();
    expect(pending).toHaveLength(0);
    expect(failed).toHaveLength(1);
    expect(failed[0].errorStatus).toBe(422);
    expect(failed[0].errorMessage).toContain('carencia sanitaria');

    const conflictBadge = document.getElementById('offlineConflictsBadge');
    expect(conflictBadge.classList.contains('hidden')).toBe(false);
    expect(conflictBadge.textContent).toContain('1 conflicto');
  });

  it('conserva la mutación como pending si el servidor responde 401 o 500', async () => {
    await enqueueMutation({
      id: 'key-500',
      endpoint: '/api/animals/1/weigh',
      method: 'POST',
      body: { weight_kg: 410 },
      label: 'Pesaje animal'
    });

    const err500 = new Error('Error interno');
    err500.status = 500;
    request.mockRejectedValueOnce(err500);

    await syncOfflineQueue();
    expect(await getPendingMutations()).toHaveLength(1);
    expect(await getFailedMutations()).toHaveLength(0);
  });

  it('permite reintentar un conflicto y lo elimina al sincronizarse con éxito', async () => {
    await enqueueMutation({
      id: 'key-retry',
      endpoint: '/api/animals/1/weigh',
      method: 'POST',
      body: { weight_kg: 395 },
      label: 'Pesaje corregido'
    });

    const err400 = new Error('Peso inválido');
    err400.status = 400;
    request.mockRejectedValueOnce(err400);
    await syncOfflineQueue();
    expect(await getFailedMutations()).toHaveLength(1);

    request.mockResolvedValueOnce({ status: 'success' });
    await retryFailedMutation('key-retry');

    expect(await getFailedMutations()).toHaveLength(0);
    expect(await getPendingMutations()).toHaveLength(0);
    expect(request).toHaveBeenLastCalledWith('/api/animals/1/weigh', expect.objectContaining({
      method: 'POST',
      headers: { 'X-Idempotency-Key': 'key-retry' }
    }));
  });
});
