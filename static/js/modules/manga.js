// AgroStock Ganadero - Módulo de Manga Rápida, Pesaje y Movimientos de Corral
import { state } from '../state.js';
import { batchesApi } from '../api.js';
import { showToast, closeModal, hapticFeedback } from '../utils/helpers.js';
import { sounds } from '../utils/sound.js';

export function initMangaInputListeners() {
  const input = document.getElementById('mangaQuantityInput');
  if (input) {
    input.addEventListener('input', () => {
      updateMangaActionLabels();
    });
  }
}

export function getSelectedQty() {
  const input = document.getElementById('mangaQuantityInput');
  if (!input) return 1;
  const val = parseInt(input.value, 10) || 1;
  return Math.max(1, val);
}

export function setSelectedQty(val) {
  const input = document.getElementById('mangaQuantityInput');
  if (!input) return;
  input.value = Math.max(1, val);
  updateMangaActionLabels();
}

export function alterSelectedQty(delta) {
  const input = document.getElementById('mangaQuantityInput');
  if (!input) return;
  let current = parseInt(input.value, 10) || 1;
  current = Math.max(1, current + delta);
  input.value = current;
  updateMangaActionLabels();
}

export function updateMangaActionLabels() {
  const qty = getSelectedQty();
  const btnSumar = document.getElementById('btnLabelSumar');
  const btnRestar = document.getElementById('btnLabelRestar');
  const btnMudar = document.getElementById('btnLabelMudar');
  const btnVender = document.getElementById('btnLabelVender');

  if (btnSumar) btnSumar.textContent = `+ ${qty}`;
  if (btnRestar) btnRestar.textContent = `- ${qty}`;
  if (btnMudar) btnMudar.textContent = `Mover ${qty}`;
  if (btnVender) btnVender.textContent = `Vender ${qty}`;

  const deathCountNotice = document.getElementById('deathCountNotice');
  if (deathCountNotice) {
    deathCountNotice.textContent = `Se restarán ${qty} cabezas por muerte/baja`;
  }
  const saleNoticeText = document.getElementById('saleNoticeText');
  if (saleNoticeText) {
    saleNoticeText.textContent = `Se darán de baja ${qty} cabezas por venta`;
  }
}

export function selectBatchForManga(batchId, switchTabCallback) {
  state.selectedMangaBatchId = batchId;
  const select = document.getElementById('mangaBatchSelect');
  if (select) select.value = batchId;
  if (typeof switchTabCallback === 'function') switchTabCallback('manga');
  onMangaBatchChange();
}

export function onMangaBatchChange() {
  const select = document.getElementById('mangaBatchSelect');
  if (!select) return;
  const bId = select.value;
  state.selectedMangaBatchId = bId;

  const batch = (state.batches || []).find(b => b.id === bId);
  const display = document.getElementById('mangaCounterDisplay');
  const padName = document.getElementById('mangaPaddockName');
  const catName = document.getElementById('mangaCategoryName');

  if (batch) {
    if (display) display.textContent = batch.head_count;
    if (padName) padName.textContent = `📍 Potrero: ${batch.paddock_name || 'Sin potrero'}`;
    if (catName) catName.textContent = `🏷️ Tipo: ${batch.category_name || 'Sin categoría'}`;
  }
}

export async function executeMangaAction(action_type, cause_reason = null, refreshCallback) {
  if (!state.selectedMangaBatchId) return;
  const qty = getSelectedQty();

  const currentBatch = (state.batches || []).find(b => b.id === state.selectedMangaBatchId);
  if (!currentBatch) return;

  const delta = (action_type === 'muerte') ? -qty : qty;
  const newCount = currentBatch.head_count + delta;
  if (newCount < 0) {
    showToast('No puedes restar más animales de los que hay en el lote', 'error');
    return;
  }

  // Actualización optimista
  currentBatch.head_count = newCount;
  const counterDisplay = document.getElementById('mangaCounterDisplay');
  if (counterDisplay) {
    counterDisplay.textContent = newCount;
    counterDisplay.classList.remove('scale-110');
    void counterDisplay.offsetWidth;
    counterDisplay.classList.add('scale-110', 'transition-transform', 'duration-150');
    setTimeout(() => counterDisplay.classList.remove('scale-110'), 200);
  }

  // Feedback háptico
  hapticFeedback(delta > 0 ? 'light' : 'warning');

  // Feedback sonoro inmediato
  if (delta > 0) {
    sounds.playPositiveChime();
    sounds.speak(`Sumadas ${qty} cabezas`);
  } else {
    sounds.playWarningTone();
    sounds.speak(`Baja de ${qty} cabezas`);
  }

  try {
    await batchesApi.quickCounter(state.selectedMangaBatchId, delta, cause_reason);
    showToast(`Registrado: ${delta > 0 ? '+' : ''}${delta} cabezas`, 'success');
    if (typeof refreshCallback === 'function') refreshCallback();
  } catch (err) {
    showToast('Error al conectar con el servidor', 'error');
  }
}

export function openMangaDeathModal() {
  updateMangaActionLabels();
  const modal = document.getElementById('mangaDeathModal');
  if (modal) modal.classList.remove('hidden');
}

export function confirmMangaDeath(refreshCallback) {
  const causeEl = document.getElementById('deathCauseSelect');
  const cause = causeEl ? causeEl.value : null;
  closeModal('mangaDeathModal');
  executeMangaAction('muerte', cause, refreshCallback);
}

export function openMovePaddockModal() {
  const qty = getSelectedQty();
  const qtyInput = document.getElementById('moveQuantityInput');
  if (qtyInput) qtyInput.value = qty;
  const modal = document.getElementById('movePaddockModal');
  if (modal) modal.classList.remove('hidden');
  updateMovePaddockPreview();
}

export function updateMovePaddockPreview() {
  const destId = document.getElementById('moveDestinationPaddock')?.value;
  const qty = parseInt(document.getElementById('moveQuantityInput')?.value, 10) || 0;
  const previewBox = document.getElementById('movePaddockLoadPreview');
  const previewTitle = document.getElementById('movePreviewTitle');
  const previewDesc = document.getElementById('movePreviewDesc');
  if (!previewBox || !destId) return;

  const destPaddock = (state.paddocks || []).find(p => p.id === destId);
  const currentBatch = (state.batches || []).find(b => b.id === state.selectedMangaBatchId);

  if (!destPaddock) {
    previewBox.classList.add('hidden');
    return;
  }

  previewBox.classList.remove('hidden');
  const destHa = destPaddock.hectares || 1;
  const avgWeight = (currentBatch && currentBatch.average_weight_kg > 0) ? currentBatch.average_weight_kg : 380;
  const movedWeight = qty * avgWeight;
  const movedEv = movedWeight / 400.0;
  const currentDestWeight = destPaddock.total_weight_kg || 0;
  const newDestWeight = currentDestWeight + movedWeight;
  const newDestEv = newDestWeight / 400.0;
  const newDestEvHa = newDestEv / destHa;

  let semaforo = '🟢 Carga Óptima';
  let semaforoColor = 'text-emerald-800 font-bold';
  if (newDestEvHa > 1.25) {
    semaforo = '🔴 Sobrepastoreo Crítico';
    semaforoColor = 'text-rose-700 font-black';
  } else if (newDestEvHa < 0.40) {
    semaforo = '🟡 Carga Baja / Holgada';
    semaforoColor = 'text-amber-800 font-bold';
  }

  if (previewTitle) previewTitle.textContent = `Impacto forrajero en ${destPaddock.name} (${destHa} ha):`;
  if (previewDesc) {
    previewDesc.innerHTML = `
      Se trasladarán <strong>${qty} cabezas</strong> (~${Math.round(movedWeight).toLocaleString()} kg = ${movedEv.toFixed(1)} EV).<br>
      Carga actual: <strong>${(destPaddock.stocking_ev_ha || 0).toFixed(2)} EV/ha</strong> ➔ Carga resultante: <strong class="${semaforoColor}">${newDestEvHa.toFixed(2)} EV/ha (${semaforo})</strong>.
    `;
  }
}

export async function confirmMovePaddock(refreshCallback) {
  const destPaddockId = document.getElementById('moveDestinationPaddock')?.value;
  const qty = parseInt(document.getElementById('moveQuantityInput')?.value, 10);

  if (!qty || qty <= 0) {
    showToast('Ingresa una cantidad válida', 'error');
    return;
  }

  try {
    await batchesApi.move({
      batch_id: state.selectedMangaBatchId,
      movement_type: 'traslado_potrero',
      quantity: qty,
      destination_paddock_id: destPaddockId
    });

    closeModal('movePaddockModal');
    sounds.playPositiveChime();
    sounds.speak(`Mudadas ${qty} cabezas`);
    showToast(`Se mudaron ${qty} cabezas correctamente`, 'success');
    if (typeof refreshCallback === 'function') refreshCallback();
  } catch (err) {
    showToast('Error al trasladar la hacienda', 'error');
  }
}

export function openSaleModal() {
  const qty = getSelectedQty();
  const qtyInput = document.getElementById('saleQuantityInput');
  if (qtyInput) qtyInput.value = qty;
  const modal = document.getElementById('saleModal');
  if (modal) modal.classList.remove('hidden');
}

export async function confirmSale(refreshCallback) {
  const qty = parseInt(document.getElementById('saleQuantityInput')?.value, 10);
  const notes = document.getElementById('saleNotesInput')?.value.trim();

  if (!qty || qty <= 0) {
    showToast('Ingresa una cantidad válida', 'error');
    return;
  }

  try {
    await batchesApi.move({
      batch_id: state.selectedMangaBatchId,
      movement_type: 'venta',
      quantity: qty,
      notes: notes || `Venta de ${qty} cabezas`
    });

    closeModal('saleModal');
    sounds.playPositiveChime();
    sounds.speak(`Venta de ${qty} cabezas guardada`);
    showToast(`Venta de ${qty} cabezas guardada`, 'success');
    if (typeof refreshCallback === 'function') refreshCallback();
  } catch (err) {
    showToast('Error al registrar la venta', 'error');
  }
}
