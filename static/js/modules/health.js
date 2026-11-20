// AgroStock Ganadero - Módulo de Sanidad, Tratamientos y Libro Sanitario Oficial
import { state } from '../state.js';
import { healthApi } from '../api.js';
import { showToast } from '../utils/helpers.js';
import { sounds } from '../utils/sound.js';

export async function loadHealthEvents() {
  try {
    state.healthEvents = await healthApi.getAll();

    const total = state.healthEvents.length;
    const activeCount = state.healthEvents.filter(e => e.is_active_withdrawal).length;
    const readyCount = total - activeCount;

    const countAll = document.getElementById('countHealthAll');
    const countActive = document.getElementById('countHealthActive');
    const countReady = document.getElementById('countHealthReady');

    if (countAll) countAll.textContent = total;
    if (countActive) countActive.textContent = activeCount;
    if (countReady) countReady.textContent = readyCount;

    applyHealthFilters();
  } catch (err) {
    console.error('Error al cargar eventos sanitarios:', err);
  }
}

export function setHealthStatusFilter(status) {
  state.healthFilterStatus = status;

  const btnAll = document.getElementById('filterHealthAll');
  const btnActive = document.getElementById('filterHealthActive');
  const btnReady = document.getElementById('filterHealthReady');

  const activeClasses = "px-3 sm:px-4 py-2 rounded-lg font-black text-xs sm:text-sm transition bg-white text-slate-900 shadow-sm whitespace-nowrap";
  const inactiveClasses = "px-3 sm:px-4 py-2 rounded-lg font-black text-xs sm:text-sm transition text-slate-600 hover:text-slate-900 whitespace-nowrap";

  if (btnAll) btnAll.className = status === 'all' ? activeClasses : inactiveClasses;
  if (btnActive) btnActive.className = status === 'active' ? activeClasses : inactiveClasses;
  if (btnReady) btnReady.className = status === 'ready' ? activeClasses : inactiveClasses;

  applyHealthFilters();
}

export function sortHealthTable(column) {
  if (state.healthSortColumn === column) {
    state.healthSortDirection = state.healthSortDirection === 'asc' ? 'desc' : 'asc';
  } else {
    state.healthSortColumn = column;
    state.healthSortDirection = (column === 'vacuna' || column === 'lote') ? 'asc' : 'desc';
  }

  updateSortHeaderIcons();
  applyHealthFilters();
}

export function updateSortHeaderIcons() {
  const columns = ['vacuna', 'lote', 'cantidad', 'aplicado', 'apto_faena', 'cantidad_consumida'];
  const labels = {
    vacuna: 'Vacuna',
    lote: 'Lote',
    cantidad: 'Cantidad',
    aplicado: 'Fecha de Aplicación',
    apto_faena: 'Días Faltantes de Carencia',
    cantidad_consumida: 'Cantidad Consumida'
  };

  columns.forEach(col => {
    const icon = document.getElementById(`sortIcon-${col}`);
    if (!icon) return;

    if (state.healthSortColumn === col) {
      icon.textContent = state.healthSortDirection === 'asc' ? ' ▲' : ' ▼';
      icon.className = 'text-xs font-black text-emerald-700';
    } else {
      icon.textContent = ' ↕';
      icon.className = 'text-xs font-black text-slate-400';
    }
  });

  const activeLabel = document.getElementById('activeSortLabel');
  if (activeLabel) {
    if (state.healthSortColumn) {
      const orderTxt = state.healthSortDirection === 'asc' ? 'A a la Z / menor a mayor' : 'Z a la A / mayor a menor';
      activeLabel.textContent = `Orden: ${labels[state.healthSortColumn]} (${orderTxt})`;
    } else {
      activeLabel.textContent = 'Sin orden activo';
    }
  }
}

export function clearHealthFilters() {
  const input = document.getElementById('healthSearchInput');
  if (input) input.value = '';
  state.healthFilterText = '';
  state.healthSortColumn = null;
  state.healthSortDirection = 'asc';
  updateSortHeaderIcons();
  setHealthStatusFilter('all');
}

export function applyHealthFilters() {
  const searchInput = document.getElementById('healthSearchInput');
  const query = (searchInput ? searchInput.value : '').toLowerCase().trim();
  state.healthFilterText = query;

  if (!state.healthEvents) return;

  let filtered = state.healthEvents.filter(e => {
    const matchesText = !query || 
      (e.supply_name && e.supply_name.toLowerCase().includes(query)) ||
      (e.batch_name && e.batch_name.toLowerCase().includes(query));

    let matchesStatus = true;
    if (state.healthFilterStatus === 'active') {
      matchesStatus = e.is_active_withdrawal === true;
    } else if (state.healthFilterStatus === 'ready') {
      matchesStatus = e.is_active_withdrawal === false;
    }

    return matchesText && matchesStatus;
  });

  if (state.healthSortColumn) {
    const col = state.healthSortColumn;
    const isAsc = state.healthSortDirection === 'asc';
    const mult = isAsc ? 1 : -1;

    filtered.sort((a, b) => {
      if (col === 'vacuna') {
        const nameA = (a.supply_name || '').toLowerCase();
        const nameB = (b.supply_name || '').toLowerCase();
        return nameA.localeCompare(nameB, 'es', { sensitivity: 'base' }) * mult;
      }
      if (col === 'lote') {
        const loteA = (a.batch_name || '').toLowerCase();
        const loteB = (b.batch_name || '').toLowerCase();
        return loteA.localeCompare(loteB, 'es', { sensitivity: 'base' }) * mult;
      }
      if (col === 'cantidad') {
        const qtyA = Number(a.heads_treated) || 0;
        const qtyB = Number(b.heads_treated) || 0;
        return (qtyA - qtyB) * mult;
      }
      if (col === 'aplicado') {
        const dateA = new Date(a.application_date || '1970-01-01').getTime();
        const dateB = new Date(b.application_date || '1970-01-01').getTime();
        return (dateA - dateB) * mult;
      }
      if (col === 'apto_faena') {
        const daysA = Number(a.days_left) || 0;
        const daysB = Number(b.days_left) || 0;
        return (daysA - daysB) * mult;
      }
      if (col === 'cantidad_consumida') {
        const consA = Number(a.total_consumed) || 0;
        const consB = Number(b.total_consumed) || 0;
        return (consA - consB) * mult;
      }
      return 0;
    });
  }

  const tbody = document.getElementById('healthTreatmentsTableBody');
  const feedback = document.getElementById('healthFilterFeedback');

  if (feedback) {
    feedback.textContent = `Mostrando ${filtered.length} de ${state.healthEvents.length} tratamientos`;
  }

  if (!tbody) return;

  if (filtered.length === 0) {
    tbody.innerHTML = `
      <tr>
        <td colspan="6" class="text-center py-8 text-slate-400 font-bold">
          No se encontraron tratamientos con los filtros seleccionados.
        </td>
      </tr>
    `;
    return;
  }

  tbody.innerHTML = filtered.map(e => {
    const isUnderWithdrawal = e.is_active_withdrawal;
    return `
      <tr class="hover:bg-slate-50 transition">
        <td class="py-3.5 px-4 font-black text-slate-900">
          <div class="flex items-center space-x-2">
            <span class="p-1.5 bg-emerald-100 text-emerald-800 rounded-lg"><i data-lucide="syringe" class="w-4 h-4"></i></span>
            <span>${e.supply_name}</span>
          </div>
        </td>
        <td class="py-3.5 px-4 font-bold text-slate-800">
          <div>${e.batch_name}</div>
          <div class="text-xs font-semibold text-slate-400">${e.operator_name || 'Personal de campo'}</div>
        </td>
        <td class="py-3.5 px-4 text-center font-black text-slate-900 text-base">
          ${e.heads_treated} <span class="text-xs font-bold text-slate-500">cab</span>
        </td>
        <td class="py-3.5 px-4 text-center font-bold text-slate-700">
          ${e.application_date}
        </td>
        <td class="py-3.5 px-4">
          ${isUnderWithdrawal ? `
            <div class="inline-flex flex-col">
              <span class="bg-rose-100 text-rose-800 border border-rose-300 text-xs px-2.5 py-1 rounded-full font-black flex items-center space-x-1">
                <span class="w-2 h-2 bg-rose-600 rounded-full animate-ping"></span>
                <span>Faltan ${e.days_left} días</span>
              </span>
              <span class="text-xs text-rose-700 font-bold mt-1">Apto: ${e.withdrawal_end_date}</span>
            </div>
          ` : `
            <div class="inline-flex flex-col">
              <span class="bg-emerald-100 text-emerald-800 border border-emerald-300 text-xs px-2.5 py-1 rounded-full font-black">
                ✅ Apto para faena
              </span>
              ${e.withdrawal_end_date ? `<span class="text-xs text-slate-500 font-medium mt-1">Venció: ${e.withdrawal_end_date}</span>` : ''}
            </div>
          `}
        </td>
        <td class="py-3.5 px-4 text-right font-black text-slate-900 text-base">
          ${e.total_consumed} <span class="text-xs font-bold text-slate-500">${e.unit_of_measure}</span>
          <div class="text-xs font-normal text-slate-400">(${e.dose_per_head} ${e.unit_of_measure}/cab)</div>
        </td>
      </tr>
    `;
  }).join('');

  if (window.lucide && typeof window.lucide.createIcons === 'function') {
    window.lucide.createIcons();
  }
}

export function onHealthBatchSelect() {
  const sel = document.getElementById('healthBatchSelect');
  if (!sel || !sel.selectedOptions[0]) return;
  const heads = sel.selectedOptions[0].getAttribute('data-heads');
  const headsInput = document.getElementById('healthHeadsTreated');
  if (headsInput) headsInput.value = heads || 1;
  calculateHealthConsumption();
}

export function onHealthSupplySelect() {
  const sel = document.getElementById('healthSupplySelect');
  if (!sel || !sel.selectedOptions[0]) return;
  const withdrawal = sel.selectedOptions[0].getAttribute('data-withdrawal');
  const preview = document.getElementById('healthWithdrawalText');
  if (preview) {
    preview.textContent = `${withdrawal} días de espera`;
  }
  calculateHealthConsumption();
}

export function calculateHealthConsumption() {
  const heads = parseFloat(document.getElementById('healthHeadsTreated')?.value) || 0;
  const dose = parseFloat(document.getElementById('healthDosePerHead')?.value) || 0;
  const total = (heads * dose).toFixed(1);

  const sel = document.getElementById('healthSupplySelect');
  const unit = sel && sel.selectedOptions[0] ? sel.selectedOptions[0].getAttribute('data-unit') : 'ml';
  const display = document.getElementById('healthTotalDisplay');
  if (display) display.textContent = `${total} ${unit}`;
}

export async function submitHealthEvent(e, refreshCallback, switchTabCallback) {
  if (e && typeof e.preventDefault === 'function') e.preventDefault();

  const batchId = document.getElementById('healthBatchSelect').value;
  const supplyId = document.getElementById('healthSupplySelect').value;
  const heads = parseInt(document.getElementById('healthHeadsTreated').value, 10);
  const dose = parseFloat(document.getElementById('healthDosePerHead').value);
  const whId = document.getElementById('healthWarehouseSelect').value;
  const operator = document.getElementById('healthOperatorName').value;

  try {
    await healthApi.recordEvent({
      batch_id: batchId,
      supply_id: supplyId,
      heads_treated: heads,
      dose_per_head: dose,
      warehouse_id: whId,
      operator_name: operator
    });

    sounds.playPositiveChime();
    showToast('Tratamiento guardado y stock descontado', 'success');
    if (typeof refreshCallback === 'function') await refreshCallback();
    if (typeof switchTabCallback === 'function') switchTabCallback('tratamientos');
  } catch (err) {
    showToast(err.message || 'Error al guardar el tratamiento', 'error');
  }
}
