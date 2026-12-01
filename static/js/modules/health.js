// AgroStock Ganadero - Módulo de Sanidad, Tratamientos y Libro Sanitario Oficial
import { state } from '../state.js';
import { healthApi, healthScheduleApi } from '../api.js';
import { showToast, escapeHtml } from '../utils/helpers.js';
import { sounds } from '../utils/sound.js';
import { getActiveRole } from './rbac.js';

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
              <span class="bg-rose-100 text-rose-800 border border-rose-300 text-xs px-2.5 py-1 rounded font-black flex items-center space-x-1">
                <span class="w-2 h-2 bg-rose-600 rounded-full animate-ping"></span>
                <span>Faltan ${e.days_left} días</span>
              </span>
              <span class="text-xs text-rose-700 font-bold mt-1">Apto: ${e.withdrawal_end_date}</span>
            </div>
          ` : `
            <div class="inline-flex flex-col">
              <span class="bg-emerald-100 text-emerald-800 border border-emerald-300 text-xs px-2.5 py-1 rounded font-black">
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

function findMatchedHealthSupply() {
  const input = document.getElementById('healthSupplyInput');
  const typedName = input ? input.value.trim().toLowerCase() : '';
  if (!typedName || !Array.isArray(state.supplies)) return null;
  const pharma = state.supplies.filter(s => s.supply_type === 'medicamento' || s.supply_type === 'vacuna');
  return pharma.find(s => (s.name || '').trim().toLowerCase() === typedName)
    || state.supplies.find(s => (s.name || '').trim().toLowerCase() === typedName)
    || null;
}

export function onHealthSupplySelect() {
  const input = document.getElementById('healthSupplyInput');
  const preview = document.getElementById('healthWithdrawalText');
  if (preview) {
    const typedName = input ? input.value.trim() : '';
    const matched = findMatchedHealthSupply();
    if (!typedName) {
      preview.textContent = '-';
    } else if (matched) {
      preview.textContent = `${matched.withdrawal_days || 0} días de espera`;
    } else {
      preview.textContent = '0 días de espera (nuevo)';
    }
  }
  calculateHealthConsumption();
}

export function calculateHealthConsumption() {
  const heads = parseFloat(document.getElementById('healthHeadsTreated')?.value) || 0;
  const dose = parseFloat(document.getElementById('healthDosePerHead')?.value) || 0;
  const total = (heads * dose).toFixed(1);

  const matched = findMatchedHealthSupply();
  const unit = matched && matched.unit_of_measure ? matched.unit_of_measure : 'ml';
  const display = document.getElementById('healthTotalDisplay');
  if (display) display.textContent = `${total} ${unit}`;
}

export async function submitHealthEvent(e, refreshCallback, switchTabCallback) {
  if (e && typeof e.preventDefault === 'function') e.preventDefault();

  const batchId = document.getElementById('healthBatchSelect').value;
  const supplyInput = document.getElementById('healthSupplyInput');
  const supplyName = supplyInput ? supplyInput.value.trim() : '';
  if (!supplyName) {
    showToast('Escribí o seleccioná un medicamento o vacuna', 'error');
    return;
  }

  const matched = findMatchedHealthSupply();
  const heads = parseInt(document.getElementById('healthHeadsTreated').value, 10);
  const dose = parseFloat(document.getElementById('healthDosePerHead').value);
  const whId = document.getElementById('healthWarehouseSelect').value;
  const operator = document.getElementById('healthOperatorName').value;

  try {
    await healthApi.recordEvent({
      batch_id: batchId,
      supply_id: matched ? matched.id : null,
      supply_name: supplyName,
      heads_treated: heads,
      dose_per_head: dose,
      warehouse_id: whId,
      operator_name: operator
    });

    if (supplyInput) supplyInput.value = '';
    sounds.playPositiveChime();
    showToast('Tratamiento guardado', 'success');
    if (typeof refreshCallback === 'function') await refreshCallback();
    if (typeof switchTabCallback === 'function') switchTabCallback('tratamientos');
  } catch (err) {
    showToast(err.message || 'Error al guardar el tratamiento', 'error');
  }
}

// ==================== PLAN SANITARIO PREVENTIVO ====================

let scheduleStatusFilter = 'all';

export function populateSanitaryScheduleSelects() {
  const bSel = document.getElementById('campBatchSelect');
  if (bSel && state.batches) {
    bSel.innerHTML = '<option value="">Todo el rodeo activo</option>' +
      state.batches.map(b => `<option value="${b.id}">${b.name} (${b.head_count} cab)</option>`).join('');
  }
  const sSel = document.getElementById('campSupplySelect');
  if (sSel && state.supplies) {
    const pharma = state.supplies.filter(s => s.supply_type === 'medicamento' || s.supply_type === 'vacuna');
    sSel.innerHTML = '<option value="">Sin insumo asociado</option>' +
      pharma.map(s => `<option value="${s.id}">${s.name} (${s.withdrawal_days || 0}d)</option>`).join('');
  }
  const wSel = document.getElementById('campExecWarehouseSelect');
  if (wSel && state.warehouses) {
    wSel.innerHTML = '<option value="">No descontar depósito</option>' +
      state.warehouses.map(w => `<option value="${w.id}">${w.name}</option>`).join('');
  }
  const dateInput = document.getElementById('campDate');
  if (dateInput && !dateInput.value) {
    dateInput.value = new Date().toISOString().slice(0, 10);
  }
}

export async function loadSanitarySchedule() {
  try {
    populateSanitaryScheduleSelects();
    const campaigns = await healthScheduleApi.getAll();
    state.sanitaryCampaigns = campaigns;

    const overdue = campaigns.filter(c => c.computed_status === 'vencida').length;
    const upcoming = campaigns.filter(c => c.computed_status === 'proxima').length;
    const pending = campaigns.filter(c => c.computed_status === 'pendiente').length;
    const completed = campaigns.filter(c => c.computed_status === 'completada').length;

    const elOver = document.getElementById('scheduleCountOverdue');
    const elUp = document.getElementById('scheduleCountUpcoming');
    const elPen = document.getElementById('scheduleCountPending');
    const elCom = document.getElementById('scheduleCountCompleted');
    if (elOver) elOver.textContent = overdue;
    if (elUp) elUp.textContent = upcoming;
    if (elPen) elPen.textContent = pending;
    if (elCom) elCom.textContent = completed;

    renderSanitarySchedule();
  } catch (err) {
    console.error('Error al cargar calendario sanitario:', err);
  }
}

export function setScheduleFilter(status) {
  scheduleStatusFilter = status;
  ['all', 'vencida', 'proxima', 'pendiente', 'completada'].forEach(st => {
    const btn = document.getElementById(`schedFilter-${st}`);
    if (btn) {
      btn.className = st === status
        ? 'px-3 py-1.5 rounded-lg text-xs font-black bg-slate-900 text-white'
        : 'px-3 py-1.5 rounded-lg text-xs font-bold bg-slate-100 text-slate-700';
    }
  });
  renderSanitarySchedule();
}

export function renderSanitarySchedule() {
  const container = document.getElementById('sanitaryScheduleList');
  if (!container) return;

  const list = (state.sanitaryCampaigns || []).filter(c =>
    scheduleStatusFilter === 'all' || c.computed_status === scheduleStatusFilter
  );

  if (list.length === 0) {
    container.innerHTML = `<div class="col-span-full p-6 text-center bg-white dark:bg-slate-900 rounded-lg border border-slate-200 dark:border-slate-800 text-slate-400 font-bold text-sm">No hay campañas sanitarias en esta categoría</div>`;
    return;
  }

  const canExecute = ['OWNER', 'VET'].includes(getActiveRole());
  const statusStyles = {
    vencida: 'border-rose-300 bg-rose-50/70 dark:bg-rose-950/20',
    proxima: 'border-amber-300 bg-amber-50/70 dark:bg-amber-950/20',
    pendiente: 'border-slate-200 bg-white dark:bg-slate-900',
    completada: 'border-emerald-200 bg-emerald-50/40 dark:bg-emerald-950/20 opacity-85'
  };
  const badgeStyles = {
    vencida: 'bg-rose-600 text-white',
    proxima: 'bg-amber-500 text-slate-950',
    pendiente: 'bg-sky-100 text-sky-800',
    completada: 'bg-emerald-600 text-white'
  };
  const badgeLabels = {
    vencida: '⚠️ VENCIDA',
    proxima: '⏳ PRÓXIMA',
    pendiente: '📅 PROGRAMADA',
    completada: '✅ COMPLETADA'
  };

  container.innerHTML = list.map(c => {
    const st = c.computed_status || c.status || 'pendiente';
    const isCompleted = st === 'completada';
    const daysText = isCompleted
      ? `Aplicada el ${c.completed_date || '-'}`
      : (c.days_until_due < 0 ? `Vencida hace ${Math.abs(c.days_until_due)} día(s)` : (c.days_until_due === 0 ? 'Vence HOY' : `Faltan ${c.days_until_due} día(s)`));

    return `
      <div class="p-4 rounded-lg border-2 shadow-sm flex flex-col justify-between gap-3 ${statusStyles[st] || statusStyles.pendiente}">
        <div class="space-y-1.5">
          <div class="flex items-start justify-between gap-2">
            <h4 class="font-black text-slate-900 dark:text-white text-base leading-tight">${c.name}</h4>
            <span class="text-[10px] font-black px-2 py-0.5 rounded whitespace-nowrap ${badgeStyles[st] || badgeStyles.pendiente}">
              ${badgeLabels[st] || st.toUpperCase()}
            </span>
          </div>
          <div class="flex flex-wrap gap-2 text-xs font-semibold text-slate-600 dark:text-slate-400">
            <span>📌 ${c.campaign_type.toUpperCase()}</span>
            <span>• 🐄 ${c.batch_name || c.category_name || 'Todo el rodeo'}</span>
            <span>• 📅 ${c.scheduled_date} (${daysText})</span>
          </div>
          <div class="text-xs text-slate-500 dark:text-slate-400 font-medium">
            💊 ${c.supply_name || 'Sin insumo asignado'} (${c.dose_per_head || 0} ${c.unit_of_measure || 'u'}/cab)
            ${c.recurrence_days > 0 ? ` • 🔁 Cada ${c.recurrence_days} días` : ''}
          </div>
          ${c.notes ? `<p class="text-xs text-slate-500 italic">${c.notes}</p>` : ''}
        </div>
        ${canExecute && !isCompleted ? `
          <div class="flex items-center justify-end gap-2 pt-2 border-t border-slate-200/70 dark:border-slate-700/70">
            <button onclick="window.completeSanitaryCampaign('${c.id}')" class="px-3 py-1.5 bg-emerald-700 hover:bg-emerald-800 text-white font-black text-xs rounded-xl shadow transition">
              ✅ Ejecutar y Registrar en Libro
            </button>
            <button onclick="window.deleteSanitaryCampaign('${c.id}')" class="px-2.5 py-1.5 bg-slate-200 hover:bg-rose-100 text-slate-700 hover:text-rose-700 font-bold text-xs rounded-xl transition" title="Eliminar campaña">
              🗑️
            </button>
          </div>
        ` : ''}
      </div>
    `;
  }).join('');
}

export async function submitSanitaryCampaign(e, refreshCallback) {
  if (e && typeof e.preventDefault === 'function') e.preventDefault();
  const payload = {
    name: document.getElementById('campName')?.value.trim(),
    campaign_type: document.getElementById('campType')?.value,
    scheduled_date: document.getElementById('campDate')?.value,
    target_batch_id: document.getElementById('campBatchSelect')?.value || null,
    supply_id: document.getElementById('campSupplySelect')?.value || null,
    dose_per_head: parseFloat(document.getElementById('campDose')?.value) || 2.0,
    recurrence_days: parseInt(document.getElementById('campRecurrence')?.value, 10) || 0
  };
  try {
    await healthScheduleApi.create(payload);
    sounds.playPositiveChime();
    showToast('Campaña sanitaria programada', 'success');
    const nameInput = document.getElementById('campName');
    if (nameInput) nameInput.value = '';
    await loadSanitarySchedule();
    if (typeof refreshCallback === 'function') await refreshCallback();
  } catch (err) {
    showToast(err.message || 'Error al programar campaña', 'error');
  }
}

export async function completeSanitaryCampaign(id, refreshCallback) {
  const warehouseId = document.getElementById('campExecWarehouseSelect')?.value || null;
  try {
    const res = await healthScheduleApi.complete(id, { warehouse_id: warehouseId });
    sounds.playPositiveChime();
    const nextMsg = res.next_scheduled_date ? ` Próxima programada: ${res.next_scheduled_date}.` : '';
    showToast(`Campaña ejecutada (${res.batches_treated || 0} lote(s) tratados).${nextMsg}`, 'success');
    await loadSanitarySchedule();
    await loadHealthEvents();
    if (typeof refreshCallback === 'function') await refreshCallback();
  } catch (err) {
    showToast(err.message || 'Error al ejecutar campaña', 'error');
  }
}

export async function deleteSanitaryCampaign(id, refreshCallback) {
  try {
    await healthScheduleApi.delete(id);
    showToast('Campaña eliminada', 'info');
    await loadSanitarySchedule();
    if (typeof refreshCallback === 'function') await refreshCallback();
  } catch (err) {
    showToast(err.message || 'Error al eliminar campaña', 'error');
  }
}
