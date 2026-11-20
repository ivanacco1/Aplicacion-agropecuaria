// AgroStock Ganadero - Módulo de Comida, Remedios e Inventario de Galpón
import { state } from '../state.js';
import { suppliesApi } from '../api.js';
import { showToast, closeModal } from '../utils/helpers.js';
import { sounds } from '../utils/sound.js';

export async function loadWarehouses() {
  try {
    state.warehouses = await suppliesApi.getWarehouses();
  } catch (err) {
    console.error('Error al cargar bodegas:', err);
  }
}

export async function loadSupplies() {
  try {
    state.supplies = await suppliesApi.getAll();
    renderSuppliesGrid();
  } catch (err) {
    console.error('Error al cargar insumos:', err);
  }
}

export function renderSuppliesGrid() {
  const grid = document.getElementById('suppliesGrid');
  if (!grid || !state.supplies) return;

  grid.innerHTML = state.supplies.map(s => {
    const isCritical = s.total_stock <= s.min_stock_alert;
    const isPharma = s.supply_type === 'medicamento' || s.supply_type === 'vacuna';
    return `
      <div class="bg-white p-5 rounded-2xl shadow-sm border-2 ${isCritical ? 'border-rose-400 bg-rose-50/20' : 'border-slate-200'} flex flex-col justify-between">
        <div>
          <div class="flex justify-between items-start mb-2">
            <span class="text-xs font-black uppercase px-2.5 py-1 rounded-md ${isPharma ? 'bg-purple-100 text-purple-800' : 'bg-amber-100 text-amber-900'}">
              ${isPharma ? '💊 Fármaco' : '🌾 Alimento / Insumo'}
            </span>
            ${isCritical ? '<span class="text-xs bg-rose-600 text-white font-black px-2.5 py-1 rounded-full animate-pulse">Queda Poco</span>' : ''}
          </div>
          <h4 class="font-black text-slate-900 text-lg mb-1">${s.name}</h4>
          
          ${s.withdrawal_days > 0 ? `
            <div class="text-xs font-black text-rose-700 bg-rose-100/70 px-2.5 py-1 rounded-lg inline-block mt-1">
              ⚠️ ${s.withdrawal_days} días de carencia para faena
            </div>
          ` : ''}

          <div class="mt-4 pt-3 border-t-2 border-slate-100">
            <span class="text-xs font-bold text-slate-500 uppercase block">Hay en galpón:</span>
            <div class="text-3xl font-black ${isCritical ? 'text-rose-600' : 'text-slate-900'}">
              ${s.total_stock} <span class="text-sm font-bold text-slate-500">${s.unit_of_measure}</span>
            </div>
          </div>
        </div>

        <div class="grid grid-cols-2 gap-2 mt-4 pt-3 border-t border-slate-100">
          <button onclick="window.openUseSupplyModal('${s.id}')" class="py-2.5 px-3 bg-amber-500 hover:bg-amber-600 active:scale-95 text-slate-950 font-black text-xs sm:text-sm rounded-xl flex items-center justify-center space-x-1 shadow-sm">
            <span>🚜 Usar / Dar</span>
          </button>
          <button onclick="window.openAddSupplyStockModal('${s.id}')" class="py-2.5 px-3 bg-emerald-600 hover:bg-emerald-700 active:scale-95 text-white font-black text-xs sm:text-sm rounded-xl flex items-center justify-center space-x-1 shadow-sm">
            <span>📥 Entró</span>
          </button>
        </div>
      </div>
    `;
  }).join('');
}

export function openUseSupplyModal(supplyId) {
  const supply = state.supplies.find(s => s.id === supplyId);
  if (!supply) return;
  state.activeSupplyForUse = supply;

  const titleEl = document.getElementById('useSupplyTitle');
  const subEl = document.getElementById('useSupplySubtitle');
  const unitBadge = document.getElementById('useSupplyUnitBadge');
  const qtyEl = document.getElementById('useSupplyQuantity');

  if (titleEl) titleEl.textContent = `Usar / Dar de comer: ${supply.name}`;
  if (subEl) subEl.textContent = `Stock actual disponible: ${supply.total_stock} ${supply.unit_of_measure}`;
  if (unitBadge) unitBadge.textContent = supply.unit_of_measure;
  if (qtyEl) qtyEl.value = 1;

  const modal = document.getElementById('useSupplyModal');
  if (modal) modal.classList.remove('hidden');
}

export function setUseSupplyQty(val) {
  const qtyEl = document.getElementById('useSupplyQuantity');
  if (qtyEl) qtyEl.value = val;
}

export async function confirmUseSupply(refreshCallback) {
  if (!state.activeSupplyForUse) return;
  const qty = parseFloat(document.getElementById('useSupplyQuantity').value);
  if (!qty || qty <= 0) {
    showToast('Ingresa una cantidad válida', 'error');
    return;
  }

  const wh = state.activeSupplyForUse.stocks?.find(st => st.current_quantity > 0) || state.activeSupplyForUse.stocks?.[0];
  const whId = wh ? wh.warehouse_id : state.warehouses[0]?.id;

  try {
    await suppliesApi.recordMovement({
      supply_id: state.activeSupplyForUse.id,
      warehouse_id: whId,
      movement_type: 'consumo_animal',
      quantity: qty,
      notes: `Uso / Entrega a animales (${qty} ${state.activeSupplyForUse.unit_of_measure})`
    });

    closeModal('useSupplyModal');
    sounds.playPositiveChime();
    showToast(`Se descontaron ${qty} ${state.activeSupplyForUse.unit_of_measure}`, 'success');
    if (typeof refreshCallback === 'function') refreshCallback();
  } catch (err) {
    showToast(err.message || 'Error al descontar stock', 'error');
  }
}

export function openAddSupplyStockModal(supplyId) {
  const supply = state.supplies.find(s => s.id === supplyId);
  if (!supply) return;
  state.activeSupplyForAdd = supply;

  const titleEl = document.getElementById('addSupplyTitle');
  const subEl = document.getElementById('addSupplySubtitle');
  const unitBadge = document.getElementById('addSupplyUnitBadge');
  const qtyEl = document.getElementById('addSupplyQuantity');
  const invEl = document.getElementById('addSupplyInvoice');

  if (titleEl) titleEl.textContent = `Entró Compra: ${supply.name}`;
  if (subEl) subEl.textContent = `Sumar a galpón (${supply.unit_of_measure})`;
  if (unitBadge) unitBadge.textContent = supply.unit_of_measure;
  if (qtyEl) qtyEl.value = 10;
  if (invEl) invEl.value = '';

  const modal = document.getElementById('addSupplyStockModal');
  if (modal) modal.classList.remove('hidden');
}

export async function confirmAddSupplyStock(refreshCallback) {
  if (!state.activeSupplyForAdd) return;
  const qty = parseFloat(document.getElementById('addSupplyQuantity').value);
  const inv = document.getElementById('addSupplyInvoice').value.trim();

  if (!qty || qty <= 0) {
    showToast('Ingresa una cantidad válida', 'error');
    return;
  }

  const whId = state.warehouses[0]?.id;

  try {
    await suppliesApi.recordMovement({
      supply_id: state.activeSupplyForAdd.id,
      warehouse_id: whId,
      movement_type: 'ingreso_compra',
      quantity: qty,
      reference_invoice: inv,
      notes: `Entrada de compra (${qty} ${state.activeSupplyForAdd.unit_of_measure})`
    });

    closeModal('addSupplyStockModal');
    sounds.playPositiveChime();
    showToast(`Se sumaron ${qty} ${state.activeSupplyForAdd.unit_of_measure}`, 'success');
    if (typeof refreshCallback === 'function') refreshCallback();
  } catch (err) {
    showToast('Error al sumar la compra', 'error');
  }
}

export function openSupplyMovementModal() {
  const modal = document.getElementById('supplyMovementModal');
  if (modal) modal.classList.remove('hidden');
}

export async function submitSupplyMovement(refreshCallback) {
  const supplyId = document.getElementById('supplyMoveSupplySelect').value;
  const whId = document.getElementById('supplyMoveWarehouseSelect').value;
  const qty = parseFloat(document.getElementById('supplyMoveQuantity').value);
  const inv = document.getElementById('supplyMoveInvoice').value;

  if (!qty || qty <= 0) {
    showToast('Ingresa una cantidad válida', 'error');
    return;
  }

  try {
    await suppliesApi.recordMovement({
      supply_id: supplyId,
      warehouse_id: whId,
      movement_type: 'ingreso_compra',
      quantity: qty,
      reference_invoice: inv
    });

    closeModal('supplyMovementModal');
    sounds.playPositiveChime();
    showToast('Entrada guardada', 'success');
    if (typeof refreshCallback === 'function') refreshCallback();
  } catch (err) {
    showToast('Error al guardar la entrada', 'error');
  }
}
