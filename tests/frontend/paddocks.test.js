import { beforeEach, describe, expect, it, vi } from 'vitest';
import { state } from '../../static/js/state.js';
import {
  renderPaddockCroquis,
  handleBatchDragStart,
  handlePaddockDrop,
  confirmQuickTransfer,
  openMovePaddockFor,
  onMoveCategoryFilterChange
} from '../../static/js/modules/paddocks.js';

function setupDom() {
  document.body.innerHTML = `
    <div id="paddocksCroquisView"></div>
    <div id="paddockGisMapContainer"></div>
    <div id="quickTransferModal" class="hidden">
      <span id="transferOriginName"></span>
      <span id="transferDestName"></span>
      <select id="quickTransferCategorySelect"></select>
      <select id="quickTransferBatchSelect"></select>
      <input id="quickTransferQtyInput" type="number" min="1" />
      <span id="transferHeadsCount"></span>
      <p id="quickTransferDesc"></p>
    </div>
    <div id="movePaddockModal" class="hidden">
      <select id="moveCategoryFilterSelect"></select>
      <select id="moveSourceBatchSelect"></select>
      <select id="moveDestinationPaddock">
        <option value="p-1">Potrero 1</option>
        <option value="p-2">Potrero 2</option>
      </select>
      <input id="moveQuantityInput" type="number" min="1" />
    </div>
  `;
}

describe('paddocks.js multi-categoría por potrero', () => {
  beforeEach(() => {
    setupDom();
    vi.restoreAllMocks();
    state.batches = [
      { id: 'b-vacas', paddock_id: 'p-1', paddock_name: 'Potrero 1', category_id: 'cat-v', category_name: 'Vacas', name: 'Rodeo Vacas', head_count: 50, average_weight_kg: 420 },
      { id: 'b-toros', paddock_id: 'p-1', paddock_name: 'Potrero 1', category_id: 'cat-t', category_name: 'Toros', name: 'Rodeo Toros', head_count: 10, average_weight_kg: 600 }
    ];
    state.summary = {
      paddocks: [
        {
          id: 'p-1',
          name: 'Potrero 1',
          hectares: 50,
          total_heads: 60,
          total_weight_kg: 27000,
          total_ev: 67.5,
          stocking_ev_ha: 1.35,
          rotation_level: 'optimo',
          batches: state.batches,
          categories_breakdown: [
            { category_name: 'Vacas', heads: 50 },
            { category_name: 'Toros', heads: 10 }
          ]
        },
        {
          id: 'p-2',
          name: 'Potrero 2',
          hectares: 40,
          total_heads: 0,
          total_weight_kg: 0,
          total_ev: 0,
          stocking_ev_ha: 0,
          rotation_level: 'descanso',
          batches: [],
          categories_breakdown: []
        }
      ]
    };
  });

  it('renderiza todas las categorías y lotes del mismo potrero en el croquis', () => {
    renderPaddockCroquis(state.summary.paddocks);
    const html = document.getElementById('paddocksCroquisView').innerHTML;

    expect(html).toContain('Vacas');
    expect(html).toContain('Toros');
    expect(html).toContain('Rodeo Vacas');
    expect(html).toContain('Rodeo Toros');
    expect(html).toContain('handleBatchDragStart');
  });

  it('confirmQuickTransfer envía batch_id y movement_type traslado_potrero al mover un lote arrastrado', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(JSON.stringify({ status: 'success' }), {
        status: 200,
        headers: { 'content-type': 'application/json' }
      })
    );

    const fakeEvent = {
      preventDefault: vi.fn(),
      dataTransfer: { setData: vi.fn(), effectAllowed: '' },
      currentTarget: document.createElement('div')
    };

    handleBatchDragStart(fakeEvent, 'b-toros', 'p-1', 'Potrero 1');
    handlePaddockDrop(fakeEvent, 'p-2', 'Potrero 2');

    expect(document.getElementById('quickTransferBatchSelect').value).toBe('b-toros');
    expect(document.getElementById('quickTransferQtyInput').value).toBe('10');

    const refreshCb = vi.fn();
    await confirmQuickTransfer(refreshCb);

    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('/api/batches/move');
    expect(JSON.parse(init.body)).toEqual(expect.objectContaining({
      batch_id: 'b-toros',
      movement_type: 'traslado_potrero',
      destination_paddock_id: 'p-2',
      quantity: 10
    }));
    expect(refreshCb).toHaveBeenCalledTimes(1);
  });

  it('openMovePaddockFor lista todos los tipos y lotes del potrero y permite filtrar por tipo de animal', () => {
    openMovePaddockFor('p-1');
    const catSelect = document.getElementById('moveCategoryFilterSelect');
    const catOptions = Array.from(catSelect.options).map(o => o.value);
    expect(catOptions).toEqual(['', 'cat-v', 'cat-t']);

    const sourceSelect = document.getElementById('moveSourceBatchSelect');
    expect(Array.from(sourceSelect.options).map(o => o.value)).toEqual(['b-vacas']);

    catSelect.value = 'cat-t';
    onMoveCategoryFilterChange();
    expect(Array.from(sourceSelect.options).map(o => o.value)).toEqual(['b-toros']);

    catSelect.value = '';
    onMoveCategoryFilterChange();
    expect(Array.from(sourceSelect.options).map(o => o.value)).toEqual(['__ALL__', 'b-vacas', 'b-toros']);
    expect(document.getElementById('movePaddockModal').classList.contains('hidden')).toBe(false);
  });
});
