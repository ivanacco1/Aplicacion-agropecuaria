// AgroStock Ganadero - Módulo de Guías de Carga (DTA) y Remitos de Transporte
import { state } from '../state.js';
import { dispatchesApi } from '../api.js';
import { showToast } from '../utils/helpers.js';
import { sounds } from '../utils/sound.js';

let selectedDispatchAnimalIds = new Set();

function getActiveBatchAnimals(batchId) {
  return (state.animals || []).filter(a => a.batch_id === batchId && (!a.status || a.status === 'activo'));
}

function renderDispatchAnimalsSelector(batchId) {
  const box = document.getElementById('dispatchAnimalsSelectorBox');
  const listEl = document.getElementById('dispatchAnimalsList');
  const countEl = document.getElementById('dispatchSelectedTagsCount');
  if (!box || !listEl) return;

  const animals = getActiveBatchAnimals(batchId);
  if (animals.length === 0) {
    box.classList.add('hidden');
    selectedDispatchAnimalIds.clear();
    return;
  }

  box.classList.remove('hidden');
  if (countEl) countEl.textContent = `${selectedDispatchAnimalIds.size} seleccionadas`;

  listEl.innerHTML = animals.map(a => {
    const checked = selectedDispatchAnimalIds.has(a.id);
    const inWithdrawal = Boolean(a.is_under_withdrawal);
    return `
      <label class="flex items-center justify-between gap-2 p-2 rounded-lg border cursor-pointer text-xs transition ${
        inWithdrawal
          ? 'bg-rose-50 border-rose-300 text-rose-900'
          : (checked ? 'bg-blue-50 border-blue-400 text-blue-950' : 'bg-white border-slate-200 text-slate-800 hover:bg-slate-100')
      }">
        <span class="flex items-center gap-2 min-w-0">
          <input type="checkbox" ${checked ? 'checked' : ''} onchange="window.toggleDispatchAnimal('${a.id}')" class="w-4 h-4 rounded text-blue-600">
          <span class="font-mono font-black truncate">${a.tag_number}</span>
        </span>
        <span class="flex items-center gap-1 shrink-0">
          <span class="font-bold text-slate-500">${a.weight_kg || 0}kg</span>
          ${inWithdrawal ? `<span class="text-[10px] font-black px-1.5 py-0.5 rounded bg-rose-600 text-white" title="Carencia hasta ${a.withdrawal_end_date || ''}">⚠️ ${a.withdrawal_days_left}d</span>` : ''}
        </span>
      </label>
    `;
  }).join('');
}

async function refreshDispatchWithdrawalStatus(batchId) {
  const noticeEl = document.getElementById('dispatchWithdrawalNotice');
  if (!batchId || !noticeEl) return;

  const selectedIds = Array.from(selectedDispatchAnimalIds);
  try {
    const check = await dispatchesApi.checkWithdrawal(batchId, selectedIds);
    const submitBtn = document.querySelector('#dispatchFormContainer button[onclick*="submitDispatchForm"]');
    if (check && check.has_active_withdrawal) {
      noticeEl.className = "p-4 rounded-xl border-2 bg-rose-50 border-rose-500 text-rose-950 flex items-start space-x-3";
      noticeEl.innerHTML = `
        <span class="text-3xl text-rose-600">🚨</span>
        <div>
          <span class="font-black text-sm uppercase block text-rose-900 tracking-wider">¡DESPACHO BLOQUEADO! Hacienda bajo período de carencia SENASA</span>
          <p class="text-xs text-rose-800 font-semibold mt-1">
            ${check.warning_message}
          </p>
          <span class="inline-block mt-2 text-[11px] font-black bg-rose-600 text-white px-2.5 py-0.5 rounded-full uppercase tracking-wider">
            Bloqueo Estricto (HTTP 422) — No Apto para Faena
          </span>
        </div>
      `;
      noticeEl.classList.remove('hidden');
      if (submitBtn) {
        submitBtn.disabled = true;
        submitBtn.classList.add('opacity-50', 'cursor-not-allowed');
      }
    } else {
      noticeEl.className = "p-3 rounded-xl border-2 bg-emerald-50 border-emerald-400 text-emerald-950 flex items-center space-x-2";
      noticeEl.innerHTML = `
        <span class="text-xl">✅</span>
        <span class="text-xs font-bold text-emerald-900">${selectedIds.length > 0 ? `${selectedIds.length} caravana(s) seleccionadas aptas para traslado y faena.` : 'Hacienda apta para traslado y faena. Sin carencias farmacológicas vigentes.'}</span>
      `;
      noticeEl.classList.remove('hidden');
      if (submitBtn) {
        submitBtn.disabled = false;
        submitBtn.classList.remove('opacity-50', 'cursor-not-allowed');
      }
    }
  } catch (e) {
    noticeEl.classList.add('hidden');
  }
}

function syncHeadCountFromSelectedAnimals(batchId) {
  const countEl = document.getElementById('dispatchSelectedTagsCount');
  if (countEl) countEl.textContent = `${selectedDispatchAnimalIds.size} seleccionadas`;

  if (selectedDispatchAnimalIds.size > 0) {
    const animals = getActiveBatchAnimals(batchId).filter(a => selectedDispatchAnimalIds.has(a.id));
    const headInput = document.getElementById('dispatchHeadCount');
    if (headInput) headInput.value = animals.length;

    const avgInput = document.getElementById('dispatchAvgWeight');
    const totalW = animals.reduce((acc, a) => acc + (parseFloat(a.weight_kg) || 0), 0);
    if (avgInput && totalW > 0) {
      avgInput.value = Math.round((totalW / animals.length) * 10) / 10;
    }
    updateDispatchTotalWeight();
  }
}

export async function toggleDispatchAnimal(animalId) {
  const batchId = document.getElementById('dispatchBatchSelect')?.value;
  if (selectedDispatchAnimalIds.has(animalId)) {
    selectedDispatchAnimalIds.delete(animalId);
  } else {
    selectedDispatchAnimalIds.add(animalId);
  }
  renderDispatchAnimalsSelector(batchId);
  syncHeadCountFromSelectedAnimals(batchId);
  await refreshDispatchWithdrawalStatus(batchId);
}

export async function selectCleanDispatchAnimals() {
  const batchId = document.getElementById('dispatchBatchSelect')?.value;
  selectedDispatchAnimalIds = new Set(
    getActiveBatchAnimals(batchId).filter(a => !a.is_under_withdrawal).map(a => a.id)
  );
  renderDispatchAnimalsSelector(batchId);
  syncHeadCountFromSelectedAnimals(batchId);
  await refreshDispatchWithdrawalStatus(batchId);
}

export async function clearDispatchAnimals() {
  const batchId = document.getElementById('dispatchBatchSelect')?.value;
  selectedDispatchAnimalIds.clear();
  renderDispatchAnimalsSelector(batchId);
  await refreshDispatchWithdrawalStatus(batchId);
}

export async function loadDispatches() {
  try {
    state.dispatches = await dispatchesApi.getAll();
    renderDispatches();
  } catch (e) {
    console.error('Error al cargar guías:', e);
  }
}

export function renderDispatches() {
  const tbody = document.getElementById('dispatchesTableBody');
  if (!tbody || !state.dispatches) return;

  if (state.dispatches.length === 0) {
    tbody.innerHTML = `<tr><td colspan="8" class="text-center py-6 text-slate-400 font-bold">No se han emitido guías de carga aún</td></tr>`;
    return;
  }

  tbody.innerHTML = state.dispatches.map(d => {
    const isWithdrawal = d.has_active_withdrawal === 1;

    return `
      <tr class="hover:bg-slate-50 transition">
        <td class="py-3 px-4 font-mono font-black text-slate-900">${d.dispatch_number}</td>
        <td class="py-3 px-4 font-semibold text-slate-600 text-xs">${d.dispatch_date}</td>
        <td class="py-3 px-4">
          <span class="font-bold text-slate-900 block">${d.destination_name}</span>
          <span class="text-xs text-slate-400 font-semibold">${d.destination_locality || d.destination_type}</span>
        </td>
        <td class="py-3 px-4">
          <span class="font-bold text-slate-800 block">${d.driver_name}</span>
          <span class="font-mono text-xs font-black text-slate-600 bg-slate-100 px-1.5 py-0.5 rounded">${d.truck_plate}</span>
        </td>
        <td class="py-3 px-4 text-center font-black text-slate-900 text-base">${d.head_count} <span class="text-xs font-normal text-slate-500">cab</span></td>
        <td class="py-3 px-4 text-center font-bold text-slate-700">${d.total_weight_kg ? d.total_weight_kg.toLocaleString() + ' kg' : '-'}</td>
        <td class="py-3 px-4 text-center">
          ${isWithdrawal ? `
            <span class="inline-flex items-center px-2.5 py-1 rounded-full text-xs font-black bg-rose-100 text-rose-800 border border-rose-300">
              ⚠️ En Carencia
            </span>
          ` : `
            <span class="inline-flex items-center px-2.5 py-1 rounded-full text-xs font-black bg-emerald-100 text-emerald-800 border border-emerald-300">
              🟢 Apto Faena
            </span>
          `}
        </td>
        <td class="py-3 px-4 text-right">
          <button onclick="window.viewDispatchReceipt('${d.id}')" class="px-3 py-1.5 bg-blue-600 hover:bg-blue-700 text-white font-bold text-xs rounded-xl shadow transition active:scale-95 flex items-center space-x-1 ml-auto">
            <i data-lucide="printer" class="w-3.5 h-3.5"></i>
            <span>Ver Remito</span>
          </button>
        </td>
      </tr>
    `;
  }).join('');

  if (window.lucide && typeof window.lucide.createIcons === 'function') {
    window.lucide.createIcons();
  }
}

export function initDispatchForm() {
  const sel = document.getElementById('dispatchBatchSelect');
  if (!sel || !state.batches) return;
  sel.innerHTML = state.batches.map(b => `<option value="${b.id}">${b.name} (${b.head_count} cab en ${b.paddock_name})</option>`).join('');
  onDispatchBatchChange();
}

export async function onDispatchBatchChange() {
  const sel = document.getElementById('dispatchBatchSelect');
  if (!sel) return;
  const batchId = sel.value;
  const batch = (state.batches || []).find(b => b.id === batchId);

  selectedDispatchAnimalIds.clear();

  const paddockEl = document.getElementById('dispatchOriginPaddock');
  const stockEl = document.getElementById('dispatchBatchStock');
  const avgInput = document.getElementById('dispatchAvgWeight');

  if (batch) {
    if (paddockEl) paddockEl.textContent = `📍 Potrero: ${batch.paddock_name || ''}`;
    if (stockEl) stockEl.textContent = `🐄 Stock Disponible: ${batch.head_count} cabezas`;
    if (avgInput && (!avgInput.value || avgInput.value === '0')) {
      avgInput.value = batch.average_weight_kg || 450;
    }
  }

  renderDispatchAnimalsSelector(batchId);
  await refreshDispatchWithdrawalStatus(batchId);
  updateDispatchTotalWeight();
}

export function onDispatchDestTypeChange() {
  const destType = document.getElementById('dispatchDestType')?.value;
  const nameInput = document.getElementById('dispatchDestName');
  if (nameInput && !nameInput.value) {
    if (destType === 'frigorifico') nameInput.placeholder = 'Ej: Frigorífico Rioplatense';
    else if (destType === 'remate_feria') nameInput.placeholder = 'Ej: Sociedad Rural / Mercado Ganadero';
    else if (destType === 'otro_campo') nameInput.placeholder = 'Ej: Establecimiento La Fortuna';
  }
}

export function updateDispatchTotalWeight() {
  const heads = parseInt(document.getElementById('dispatchHeadCount')?.value, 10) || 0;
  const avg = parseFloat(document.getElementById('dispatchAvgWeight')?.value) || 0;
  const total = Math.round(heads * avg);
  const display = document.getElementById('dispatchTotalWeightDisplay');
  if (display) {
    display.textContent = total.toLocaleString('es-AR') + ' kg';
  }
}

export function setDispatchAllStock() {
  const sel = document.getElementById('dispatchBatchSelect');
  if (!sel) return;
  const batch = (state.batches || []).find(b => b.id === sel.value);
  if (batch) {
    const headInput = document.getElementById('dispatchHeadCount');
    if (headInput) headInput.value = batch.head_count;
    updateDispatchTotalWeight();
  }
}

export function scrollToDispatchForm() {
  const el = document.getElementById('dispatchFormContainer');
  if (el) el.scrollIntoView({ behavior: 'smooth' });
}

export async function submitDispatchForm(refreshCallback) {
  const batchId = document.getElementById('dispatchBatchSelect')?.value;
  const destType = document.getElementById('dispatchDestType')?.value;
  const destName = document.getElementById('dispatchDestName')?.value.trim();
  const destLoc = document.getElementById('dispatchDestLoc')?.value.trim();
  const transp = document.getElementById('dispatchTranspName')?.value.trim();
  const driver = document.getElementById('dispatchDriverName')?.value.trim();
  const dni = document.getElementById('dispatchDriverDni')?.value.trim();
  const plate = document.getElementById('dispatchTruckPlate')?.value.trim();
  const heads = parseInt(document.getElementById('dispatchHeadCount')?.value, 10);
  const avgWeight = parseFloat(document.getElementById('dispatchAvgWeight')?.value) || 0;
  const deduct = document.getElementById('dispatchDeductStock')?.checked ?? true;
  const operator = document.getElementById('dispatchOperator')?.value.trim();
  const notes = document.getElementById('dispatchNotes')?.value.trim();
  const externalDte = document.getElementById('dispatchExternalDte')?.value.trim() || null;

  if (!destName) {
    showToast('Indica el nombre del establecimiento de destino', 'error');
    return;
  }
  if (!driver) {
    showToast('Indica el nombre del chofer', 'error');
    return;
  }
  if (!plate) {
    showToast('Indica la patente del camión', 'error');
    return;
  }
  if (!heads || heads <= 0) {
    showToast('Indica cuántas cabezas se van a cargar', 'error');
    return;
  }

  const batch = (state.batches || []).find(b => b.id === batchId);
  if (batch && heads > batch.head_count) {
    showToast(`No puedes cargar ${heads} cabezas porque el lote tiene solo ${batch.head_count}`, 'error');
    return;
  }

  try {
    const selectedIds = Array.from(selectedDispatchAnimalIds);
    const created = await dispatchesApi.create({
      batch_id: batchId,
      destination_type: destType,
      destination_name: destName,
      destination_locality: destLoc,
      transport_name: transp,
      driver_name: driver,
      driver_dni: dni,
      truck_plate: plate,
      head_count: selectedIds.length > 0 ? selectedIds.length : heads,
      average_weight_kg: avgWeight,
      deduct_from_stock: deduct,
      operator_name: operator || 'Encargado de Campo',
      notes: notes,
      external_dte_number: externalDte,
      animal_ids: selectedIds.length > 0 ? selectedIds : null
    });

    selectedDispatchAnimalIds.clear();
    sounds.playPositiveChime();
    sounds.speak(`Remito interno emitido: ${heads} animales`);
    showToast(`Remito ${created?.dispatch_number || ''} emitido con éxito`, 'success');

    if (typeof refreshCallback === 'function') await refreshCallback();
    await loadDispatches();
    if (created?.id) viewDispatchReceipt(created.id);
  } catch (e) {
    showToast(e.message || 'Error al emitir la guía de carga', 'error');
  }
}

export async function viewDispatchReceipt(idOrNumber) {
  try {
    const data = await dispatchesApi.getByIdOrNumber(idOrNumber);

    document.getElementById('receiptDispatchNumber').textContent = data.dispatch_number;
    document.getElementById('receiptDate').textContent = `Fecha: ${data.dispatch_date}`;
    document.getElementById('receiptTransport').textContent = data.transport_name || 'Transporte Particular';
    document.getElementById('receiptDriver').textContent = data.driver_name;
    document.getElementById('receiptDni').textContent = data.driver_dni || 'No informado';
    document.getElementById('receiptPlate').textContent = data.truck_plate;

    document.getElementById('receiptOrigin').textContent = `${data.origin_paddock_name || 'Potrero'} (${data.batch_name || 'Lote'})`;
    document.getElementById('receiptDestination').textContent = `${data.destination_name} ${data.destination_locality ? ' - ' + data.destination_locality : ''}`;
    document.getElementById('receiptCategory').textContent = data.category_name || 'Hacienda General';
    document.getElementById('receiptHeads').textContent = `${data.head_count} cab`;
    document.getElementById('receiptAvgWeight').textContent = `${data.average_weight_kg || 0} kg`;
    document.getElementById('receiptTotalWeight').textContent = `${(data.total_weight_kg || 0).toLocaleString('es-AR')} kg`;

    const animalsSection = document.getElementById('receiptAnimalsSection');
    const animalsTagsEl = document.getElementById('receiptAnimalsTags');
    if (animalsSection && animalsTagsEl) {
      if (Array.isArray(data.animals) && data.animals.length > 0) {
        animalsSection.classList.remove('hidden');
        animalsTagsEl.innerHTML = data.animals.map(a => `
          <span class="px-2 py-0.5 rounded-md bg-white border border-slate-300 font-mono text-xs font-black text-slate-800">
            🏷️ ${a.tag_number}${a.weight_kg ? ` (${a.weight_kg} kg)` : ''}
          </span>
        `).join('');
      } else {
        animalsSection.classList.add('hidden');
        animalsTagsEl.innerHTML = '';
      }
    }

    const healthBox = document.getElementById('receiptHealthDeclarationBox');
    const healthText = document.getElementById('receiptHealthText');
    if (healthBox && healthText) {
      if (data.has_active_withdrawal === 1) {
        healthBox.className = "border-2 border-rose-400 rounded-2xl p-4 bg-rose-50 space-y-1.5 text-rose-950";
        healthText.innerHTML = `<strong>⚠️ ADVERTENCIA DE CARENCIA SANITARIA:</strong> ${data.withdrawal_warning_text}`;
      } else {
        healthBox.className = "border-2 border-slate-300 rounded-2xl p-4 bg-slate-50 space-y-1.5";
        healthText.textContent = "Se certifica que la tropa arriba detallada no presenta síntomas clínicos de enfermedades infectocontagiosas ni ectoparasitarias. Se ha cumplido con los tiempos de retiro y carencia de los productos veterinarios aplicados, según la normativa vigente de SENASA.";
      }
    }

    document.getElementById('receiptNotesText').textContent = data.notes || 'Carga normal sin novedades.';
    document.getElementById('receiptOperatorSign').textContent = data.operator_name || 'Encargado de Campo';
    document.getElementById('receiptDriverSign').textContent = data.driver_name;

    const modal = document.getElementById('dispatchReceiptModal');
    if (modal) modal.classList.remove('hidden');

    if (window.lucide && typeof window.lucide.createIcons === 'function') {
      window.lucide.createIcons();
    }
  } catch (e) {
    showToast('Error al abrir el remito de carga', 'error');
  }
}
