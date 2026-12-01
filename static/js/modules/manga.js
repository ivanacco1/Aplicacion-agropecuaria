// AgroStock Ganadero - Módulo de Manga Rápida, Pesaje y Movimientos de Corral
import { state } from '../state.js';
import { batchesApi } from '../api.js';
import { showToast, closeModal, hapticFeedback } from '../utils/helpers.js';
import { sounds } from '../utils/sound.js';
import { executeWithOfflineFallback } from '../utils/offlineQueue.js';
import {
  populateMangaBatchSelect,
  populateMoveCategoryAndBatchSelectors,
  getMoveModalFilteredBatches
} from './paddocks.js';

export function onMangaCategoryFilterChange() {
  populateMangaBatchSelect();
  onMangaBatchChange();
}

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
    const res = await executeWithOfflineFallback({
      endpoint: '/api/batches/quick-counter',
      method: 'POST',
      body: {
        batch_id: state.selectedMangaBatchId,
        delta,
        action_type,
        cause_reason
      },
      label: `Manga ${delta > 0 ? '+' : ''}${delta} cab (${currentBatch.name || 'Lote'})`
    });
    if (res.offlineQueued) {
      showToast(`Sin señal: guardado en cola offline (${delta > 0 ? '+' : ''}${delta} cab)`, 'warning');
    } else {
      showToast(`Registrado: ${delta > 0 ? '+' : ''}${delta} cabezas`, 'success');
      if (typeof refreshCallback === 'function') refreshCallback();
    }
  } catch (err) {
    currentBatch.head_count -= delta;
    if (counterDisplay) counterDisplay.textContent = currentBatch.head_count;
    showToast(err.message || 'Error al registrar operación de manga', 'error');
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
  const active = (state.batches || []).filter(b => Number(b.head_count) > 0);
  populateMoveCategoryAndBatchSelectors(active, state.selectedMangaBatchId);
  const qtyInput = document.getElementById('moveQuantityInput');
  if (qtyInput) {
    qtyInput.disabled = false;
    qtyInput.value = qty;
  }
  const modal = document.getElementById('movePaddockModal');
  if (modal) modal.classList.remove('hidden');
  updateMovePaddockPreview();
}

export function updateMovePaddockPreview() {
  const destId = document.getElementById('moveDestinationPaddock')?.value;
  const sourceVal = document.getElementById('moveSourceBatchSelect')?.value || state.selectedMangaBatchId;
  const qty = parseInt(document.getElementById('moveQuantityInput')?.value, 10) || 0;
  const previewBox = document.getElementById('movePaddockLoadPreview');
  const previewTitle = document.getElementById('movePreviewTitle');
  const previewDesc = document.getElementById('movePreviewDesc');
  if (!previewBox || !destId) return;

  const destPaddock = (state.paddocks || []).find(p => p.id === destId);
  const summaryDest = (state.summary && state.summary.paddocks || []).find(p => p.id === destId) || destPaddock;

  if (!destPaddock) {
    previewBox.classList.add('hidden');
    return;
  }

  previewBox.classList.remove('hidden');
  const destHa = destPaddock.hectares || 1;
  let movedHeads = qty;
  let movedWeight = 0;

  if (sourceVal === '__ALL__') {
    const movingBatches = getMoveModalFilteredBatches().filter(b => b.paddock_id !== destId);
    movedHeads = movingBatches.reduce((sum, b) => sum + Number(b.head_count || 0), 0);
    movedWeight = movingBatches.reduce((sum, b) => {
      const w = b.average_weight_kg > 0 ? b.average_weight_kg : 380;
      return sum + (Number(b.head_count || 0) * w);
    }, 0);
  } else {
    const currentBatch = (state.batches || []).find(b => b.id === sourceVal);
    const avgWeight = (currentBatch && currentBatch.average_weight_kg > 0) ? currentBatch.average_weight_kg : 380;
    movedWeight = qty * avgWeight;
  }

  const movedEv = movedWeight / 400.0;
  const currentDestWeight = summaryDest.total_weight_kg || 0;
  const newDestWeight = currentDestWeight + movedWeight;
  const newDestEv = newDestWeight / 400.0;
  const newDestEvHa = newDestEv / destHa;

  const destBreakdown = (summaryDest.categories_breakdown && summaryDest.categories_breakdown.length > 0)
    ? summaryDest.categories_breakdown.map(c => `${c.category_name} (${c.heads})`).join(', ')
    : ((state.batches || []).filter(b => b.paddock_id === destId && Number(b.head_count) > 0).map(b => `${b.category_name || b.name} (${b.head_count})`).join(', ') || 'Potrero libre');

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
      Se trasladarán <strong>${movedHeads} cabezas</strong> (~${Math.round(movedWeight).toLocaleString()} kg = ${movedEv.toFixed(1)} EV).<br>
      En destino ya hay: <strong>${destBreakdown}</strong>.<br>
      Carga actual: <strong>${(summaryDest.stocking_ev_ha || 0).toFixed(2)} EV/ha</strong> ➔ Carga resultante: <strong class="${semaforoColor}">${newDestEvHa.toFixed(2)} EV/ha (${semaforo})</strong>.
    `;
  }
}

export async function confirmMovePaddock(refreshCallback) {
  const destPaddockId = document.getElementById('moveDestinationPaddock')?.value;
  const sourceVal = document.getElementById('moveSourceBatchSelect')?.value || state.selectedMangaBatchId;
  const qty = parseInt(document.getElementById('moveQuantityInput')?.value, 10);

  if (!destPaddockId) {
    showToast('Selecciona un potrero de destino', 'error');
    return;
  }

  try {
    if (sourceVal === '__ALL__') {
      const batchesToMove = getMoveModalFilteredBatches().filter(b => b.paddock_id !== destPaddockId);
      if (batchesToMove.length === 0) {
        showToast('Todos los lotes seleccionados ya están en ese potrero', 'warning');
        return;
      }
      let totalMoved = 0;
      let offlineQueued = false;
      for (const b of batchesToMove) {
        const res = await executeWithOfflineFallback({
          endpoint: '/api/batches/move',
          method: 'POST',
          body: {
            batch_id: b.id,
            movement_type: 'traslado_potrero',
            quantity: Number(b.head_count),
            destination_paddock_id: destPaddockId
          },
          label: `Traslado ${b.name} (${b.head_count} cab)`
        });
        totalMoved += Number(b.head_count);
        if (res && res.offlineQueued) offlineQueued = true;
      }
      closeModal('movePaddockModal');
      sounds.playPositiveChime();
      sounds.speak(`Mudadas ${totalMoved} cabezas`);
      if (offlineQueued) {
        showToast(`Sin señal: traslado de ${totalMoved} cab guardado en cola offline`, 'warning');
      } else {
        showToast(`Se mudaron ${batchesToMove.length} lotes (${totalMoved} cabezas) correctamente`, 'success');
        if (typeof refreshCallback === 'function') refreshCallback();
      }
      return;
    }

    if (!qty || qty <= 0) {
      showToast('Ingresa una cantidad válida', 'error');
      return;
    }

    const res = await executeWithOfflineFallback({
      endpoint: '/api/batches/move',
      method: 'POST',
      body: {
        batch_id: sourceVal,
        movement_type: 'traslado_potrero',
        quantity: qty,
        destination_paddock_id: destPaddockId
      },
      label: `Traslado de ${qty} cab`
    });

    closeModal('movePaddockModal');
    sounds.playPositiveChime();
    sounds.speak(`Mudadas ${qty} cabezas`);
    if (res.offlineQueued) {
      showToast(`Sin señal: traslado de ${qty} cab guardado en cola offline`, 'warning');
    } else {
      showToast(`Se mudaron ${qty} cabezas correctamente`, 'success');
      if (typeof refreshCallback === 'function') refreshCallback();
    }
  } catch (err) {
    showToast(err.message || 'Error al trasladar la hacienda', 'error');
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
    const res = await executeWithOfflineFallback({
      endpoint: '/api/batches/move',
      method: 'POST',
      body: {
        batch_id: state.selectedMangaBatchId,
        movement_type: 'venta',
        quantity: qty,
        notes: notes || `Venta de ${qty} cabezas`
      },
      label: `Venta de ${qty} cab`
    });

    closeModal('saleModal');
    sounds.playPositiveChime();
    sounds.speak(`Venta de ${qty} cabezas guardada`);
    if (res.offlineQueued) {
      showToast(`Sin señal: venta de ${qty} cab guardada en cola offline`, 'warning');
    } else {
      showToast(`Venta de ${qty} cabezas guardada`, 'success');
      if (typeof refreshCallback === 'function') refreshCallback();
    }
  } catch (err) {
    showToast(err.message || 'Error al registrar la venta', 'error');
  }
}

// ==================== PESADAS COLECTIVAS POR LOTE (BÁSCULA) ====================

export function openCollectiveWeighModal() {
  const batch = (state.batches || []).find(b => b.id === state.selectedMangaBatchId);
  if (!batch) {
    showToast('Selecciona un lote primero', 'error');
    return;
  }

  const batchLabel = document.getElementById('collectiveWeighBatchName');
  const headsInput = document.getElementById('collectiveWeighHeadsInput');
  const totalInput = document.getElementById('collectiveWeighTotalInput');
  const notesInput = document.getElementById('collectiveWeighNotesInput');

  if (batchLabel) batchLabel.textContent = `${batch.name} (Peso actual: ${batch.average_weight_kg || 0} kg/cab)`;
  if (headsInput) headsInput.value = batch.head_count || 1;
  if (totalInput) totalInput.value = '';
  if (notesInput) notesInput.value = '';

  updateCollectiveWeighPreview();
  const modal = document.getElementById('collectiveWeighModal');
  if (modal) modal.classList.remove('hidden');
  if (totalInput) setTimeout(() => totalInput.focus(), 60);
}

export function updateCollectiveWeighPreview() {
  const totalKg = parseFloat(document.getElementById('collectiveWeighTotalInput')?.value) || 0;
  const heads = parseInt(document.getElementById('collectiveWeighHeadsInput')?.value, 10) || 0;
  const previewEl = document.getElementById('collectiveWeighAvgPreview');
  if (!previewEl) return;

  if (totalKg > 0 && heads > 0) {
    const avg = Math.round((totalKg / heads) * 10) / 10;
    previewEl.textContent = `${avg.toLocaleString('es-AR')} kg / cabeza`;
  } else {
    previewEl.textContent = '0 kg / cabeza';
  }
}

export async function confirmCollectiveWeigh(refreshCallback) {
  const batchId = state.selectedMangaBatchId;
  if (!batchId) return;

  const totalKg = parseFloat(document.getElementById('collectiveWeighTotalInput')?.value);
  const heads = parseInt(document.getElementById('collectiveWeighHeadsInput')?.value, 10);
  const notes = document.getElementById('collectiveWeighNotesInput')?.value.trim() || null;

  if (!totalKg || totalKg <= 0) {
    showToast('Ingresa los kilos totales de báscula mayores a 0', 'error');
    return;
  }
  if (!heads || heads <= 0) {
    showToast('Ingresa una cantidad válida de cabezas pesadas', 'error');
    return;
  }

  const newAvg = Math.round((totalKg / heads) * 10) / 10;
  const currentBatch = (state.batches || []).find(b => b.id === batchId);
  if (currentBatch) {
    currentBatch.average_weight_kg = newAvg;
  }

  try {
    const res = await executeWithOfflineFallback({
      endpoint: `/api/batches/${encodeURIComponent(batchId)}/collective-weigh`,
      method: 'POST',
      body: {
        total_weight_kg: totalKg,
        head_count: heads,
        notes
      },
      label: `Pesada colectiva ${totalKg} kg / ${heads} cab`
    });

    closeModal('collectiveWeighModal');
    hapticFeedback('light');
    sounds.playPositiveChime();
    sounds.speak(`Promedio ${newAvg} kilos por cabeza`);

    if (res.offlineQueued) {
      showToast(`Sin señal: pesada colectiva (${newAvg} kg/cab) guardada offline`, 'warning');
    } else {
      showToast(`Pesada registrada: nuevo promedio ${newAvg} kg/cab`, 'success');
      if (typeof refreshCallback === 'function') refreshCallback();
    }
  } catch (err) {
    showToast(err.message || 'Error al guardar pesada colectiva', 'error');
  }
}

// ==================== PESAJE TÁCTIL EN MANGA (NUMPAD HÁPTICO) ====================

let numpadState = {
  animalId: null,
  earTag: null,
  value: '0',
  freshOpen: true
};

export function openQuickWeighNumpad(animalId = null, earTag = null, initialWeight = 380) {
  let label = '';
  let defaultVal = initialWeight;

  if (animalId) {
    label = `Caravana: ${earTag || animalId}`;
  } else {
    const batch = (state.batches || []).find(b => b.id === state.selectedMangaBatchId);
    if (!batch) {
      showToast('Selecciona un lote primero', 'error');
      return;
    }
    label = `Lote: ${batch.name} (${batch.head_count || 0} cab)`;
    if (batch.average_weight_kg && batch.average_weight_kg > 0) {
      defaultVal = Math.round(batch.average_weight_kg);
    }
  }

  numpadState = {
    animalId: animalId || null,
    earTag: earTag || null,
    value: String(defaultVal || 0),
    freshOpen: true
  };

  const tagEl = document.getElementById('numpadAnimalTag');
  const valEl = document.getElementById('numpadDisplayValue');
  if (tagEl) tagEl.textContent = label;
  if (valEl) valEl.textContent = numpadState.value;

  const modal = document.getElementById('quickWeighNumpadModal');
  if (modal) modal.classList.remove('hidden');
  hapticFeedback('light');
}

export function closeQuickWeighNumpad() {
  closeModal('quickWeighNumpadModal');
}

export function numpadPress(digit) {
  hapticFeedback('light');
  let cur = numpadState.value || '0';

  if (digit === '.5') {
    if (numpadState.freshOpen) {
      cur = '0.5';
    } else if (!cur.includes('.')) {
      cur = cur + '.5';
    }
    numpadState.freshOpen = false;
  } else {
    if (numpadState.freshOpen || cur === '0') {
      cur = String(digit);
      numpadState.freshOpen = false;
    } else if (cur.length < 6) {
      cur = cur + String(digit);
    }
  }

  numpadState.value = cur;
  const valEl = document.getElementById('numpadDisplayValue');
  if (valEl) valEl.textContent = cur;
}

export function numpadBackspace() {
  hapticFeedback('light');
  numpadState.freshOpen = false;
  let cur = numpadState.value || '0';
  if (cur.endsWith('.5')) {
    cur = cur.slice(0, -2);
  } else {
    cur = cur.slice(0, -1);
  }
  if (!cur) cur = '0';
  numpadState.value = cur;
  const valEl = document.getElementById('numpadDisplayValue');
  if (valEl) valEl.textContent = cur;
}

export async function confirmNumpadWeigh(refreshCallback) {
  const weight = parseFloat(numpadState.value);
  if (!weight || weight <= 0) {
    showToast('Ingresa un peso válido mayor a 0 kg', 'error');
    return;
  }

  try {
    let res;
    if (numpadState.animalId) {
      res = await executeWithOfflineFallback({
        endpoint: `/api/animals/${encodeURIComponent(numpadState.animalId)}/weigh`,
        method: 'POST',
        body: { weight_kg: weight, notes: 'Pesaje táctil en manga' },
        label: `Pesaje ${numpadState.earTag || numpadState.animalId}: ${weight} kg`
      });
    } else {
      const batchId = state.selectedMangaBatchId;
      const batch = (state.batches || []).find(b => b.id === batchId);
      if (!batch) {
        showToast('Selecciona un lote primero', 'error');
        return;
      }
      const heads = Math.max(1, parseInt(batch.head_count, 10) || 1);
      const totalKg = Math.round(weight * heads * 10) / 10;
      batch.average_weight_kg = weight;

      res = await executeWithOfflineFallback({
        endpoint: `/api/batches/${encodeURIComponent(batchId)}/collective-weigh`,
        method: 'POST',
        body: {
          total_weight_kg: totalKg,
          head_count: heads,
          notes: 'Pesaje táctil en manga'
        },
        label: `Pesaje manga ${batch.name}: ${weight} kg/cab`
      });
    }

    closeQuickWeighNumpad();
    hapticFeedback('light');
    sounds.playPositiveChime();
    sounds.speak(`${weight} kilos`);

    if (res.offlineQueued) {
      showToast(`Sin señal: pesaje (${weight} kg) guardado en cola offline`, 'warning');
    } else {
      showToast(`Pesaje registrado: ${weight} kg`, 'success');
      if (typeof refreshCallback === 'function') refreshCallback();
    }
  } catch (err) {
    showToast(err.message || 'Error al registrar pesada en manga', 'error');
  }
}
