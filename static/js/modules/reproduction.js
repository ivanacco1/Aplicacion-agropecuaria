// AgroStock Ganadero - Módulo de Cría, Reproducción, Entores, Tactos, Destete y Pase de Categoría
import { state } from '../state.js';
import { reproductionApi, batchesApi } from '../api.js';
import { showToast } from '../utils/helpers.js';
import { sounds } from '../utils/sound.js';

export function populateCriaSelects() {
  const batches = state.batches || [];
  const paddocks = state.paddocks || [];
  const categories = state.categories || [];
  const batchOpts = batches.map(b => `<option value="${b.id}">${b.name} — ${b.category_name || 'Sin tipo'} (${b.head_count} cab en ${b.paddock_name || 'Potrero'})</option>`).join('');

  ['seasonFemaleBatch', 'checkBatchSelect', 'weanMotherBatch', 'reclassBatch'].forEach(id => {
    const el = document.getElementById(id);
    if (el) el.innerHTML = batchOpts;
  });

  const weanPad = document.getElementById('weanTargetPaddock');
  if (weanPad) {
    weanPad.innerHTML = paddocks.map(p => `<option value="${p.id}">${p.name} (${p.hectares} ha)</option>`).join('');
  }

  const catOpts = categories.map(c => `<option value="${c.id}">${c.name}</option>`).join('');
  const weanCat = document.getElementById('weanTargetCategory');
  if (weanCat) {
    weanCat.innerHTML = categories.map(c => `<option value="${c.id}" ${(c.name || '').toLowerCase().includes('terner') ? 'selected' : ''}>${c.name}</option>`).join('');
  }
  const reclassCat = document.getElementById('reclassTargetCategory');
  if (reclassCat) reclassCat.innerHTML = catOpts;

  const startEl = document.getElementById('seasonStartDate');
  if (startEl && !startEl.value) startEl.value = new Date().toISOString().slice(0, 10);
}

export async function loadReproductionData() {
  try {
    populateCriaSelects();
    const [seasons, checks, metrics] = await Promise.all([
      reproductionApi.getSeasons(),
      reproductionApi.getPregnancyChecks(),
      reproductionApi.getMetrics()
    ]);

    state.breedingSeasons = seasons;
    state.pregnancyChecks = checks;
    state.reproductionMetrics = metrics;

    const seasonSel = document.getElementById('checkSeasonSelect');
    if (seasonSel) {
      seasonSel.innerHTML = '<option value="">Sin entore asociado</option>' +
        seasons.map(s => `<option value="${s.id}">${s.name}</option>`).join('');
    }

    if (metrics) {
      const elRate = document.getElementById('criaPregnancyRate');
      const elChecked = document.getElementById('criaCheckedCount');
      const elBreakdown = document.getElementById('criaStageBreakdown');
      const elEmpty = document.getElementById('criaEmptyHeads');
      const elActive = document.getElementById('criaActiveSeasons');
      const elWeaned = document.getElementById('criaWeanedCount');

      if (elRate) elRate.textContent = `${metrics.pregnancy_rate_pct || 0}%`;
      if (elChecked) elChecked.textContent = `${metrics.total_checked_heads || 0} tactadas`;
      if (elBreakdown) elBreakdown.textContent = `${metrics.cabeza_heads || 0} / ${metrics.cuerpo_heads || 0} / ${metrics.cola_heads || 0}`;
      if (elEmpty) elEmpty.textContent = metrics.empty_heads || 0;
      if (elActive) elActive.textContent = metrics.active_seasons_count || 0;
      if (elWeaned) elWeaned.textContent = metrics.weaned_count || 0;
    }

    const seasonsList = document.getElementById('breedingSeasonsList');
    if (seasonsList) {
      seasonsList.innerHTML = seasons.length === 0
        ? `<p class="text-xs text-slate-400 font-bold text-center py-2">Sin servicios/entores registrados</p>`
        : seasons.map(s => `
          <div class="p-2.5 rounded-md bg-slate-50 border border-slate-200 text-xs flex justify-between items-center gap-2">
            <div>
              <span class="font-black text-slate-900 block">${s.name}</span>
              <span class="text-slate-500 font-semibold">${s.female_batch_name || 'Rodeo'} • Inicio: ${s.start_date} • ${s.bull_count || 0} toros</span>
            </div>
            <span class="px-2 py-0.5 rounded font-black text-[10px] uppercase ${
              s.venereal_test_status === 'negativo_apto' ? 'bg-emerald-100 text-emerald-800' :
              (s.venereal_test_status === 'positivo_bloqueado' ? 'bg-rose-100 text-rose-800' : 'bg-amber-100 text-amber-800')
            }">${s.venereal_test_status}</span>
          </div>
        `).join('');
    }

    const checksList = document.getElementById('pregnancyChecksList');
    if (checksList) {
      checksList.innerHTML = checks.length === 0
        ? `<p class="text-xs text-slate-400 font-bold text-center py-2">Sin tactos registrados aún</p>`
        : checks.slice(0, 10).map(c => `
          <div class="p-2.5 rounded-md bg-slate-50 border border-slate-200 text-xs flex justify-between items-center gap-2">
            <div>
              <span class="font-black text-slate-900 block">${c.batch_name || c.animal_tag || 'Tacto'} (${c.heads_checked} cab)</span>
              <span class="text-slate-500 font-semibold">${c.check_date}${c.season_name ? ' • ' + c.season_name : ''}</span>
            </div>
            <span class="px-2 py-0.5 rounded font-black text-[10px] uppercase ${
              c.result === 'vacia' ? 'bg-rose-100 text-rose-800' : 'bg-emerald-100 text-emerald-800'
            }">${c.result}</span>
          </div>
        `).join('');
    }
  } catch (err) {
    console.error('Error al cargar datos de cría/reproducción:', err);
  }
}

export async function submitBreedingSeason(e, refreshCallback) {
  if (e && typeof e.preventDefault === 'function') e.preventDefault();
  const payload = {
    name: document.getElementById('seasonName')?.value.trim(),
    female_batch_id: document.getElementById('seasonFemaleBatch')?.value,
    venereal_test_status: document.getElementById('seasonVenerealStatus')?.value,
    start_date: document.getElementById('seasonStartDate')?.value,
    bull_count: parseInt(document.getElementById('seasonBullCount')?.value, 10) || 0
  };
  try {
    await reproductionApi.createSeason(payload);
    sounds.playPositiveChime();
    showToast('Servicio / Entore registrado', 'success');
    const nameEl = document.getElementById('seasonName');
    if (nameEl) nameEl.value = '';
    await loadReproductionData();
    if (typeof refreshCallback === 'function') await refreshCallback();
  } catch (err) {
    showToast(err.message || 'Error al registrar entore', 'error');
  }
}

export async function submitPregnancyCheck(e, refreshCallback) {
  if (e && typeof e.preventDefault === 'function') e.preventDefault();
  const payload = {
    breeding_season_id: document.getElementById('checkSeasonSelect')?.value || null,
    batch_id: document.getElementById('checkBatchSelect')?.value,
    result: document.getElementById('checkResultSelect')?.value,
    heads_checked: parseInt(document.getElementById('checkHeadsCount')?.value, 10) || 1
  };
  try {
    await reproductionApi.recordPregnancyCheck(payload);
    sounds.playPositiveChime();
    showToast('Tacto / Ecografía registrado', 'success');
    await loadReproductionData();
    if (typeof refreshCallback === 'function') await refreshCallback();
  } catch (err) {
    showToast(err.message || 'Error al registrar tacto', 'error');
  }
}

export async function submitWeaning(e, refreshCallback) {
  if (e && typeof e.preventDefault === 'function') e.preventDefault();
  const motherBatchId = document.getElementById('weanMotherBatch')?.value;
  const payload = {
    calf_count: parseInt(document.getElementById('weanCalfCount')?.value, 10),
    target_paddock_id: document.getElementById('weanTargetPaddock')?.value,
    target_category_id: document.getElementById('weanTargetCategory')?.value,
    new_batch_name: document.getElementById('weanBatchName')?.value.trim() || null,
    average_weight_kg: parseFloat(document.getElementById('weanAvgWeight')?.value) || 165
  };
  try {
    const res = await batchesApi.wean(motherBatchId, payload);
    sounds.playPositiveChime();
    showToast(`Destete ejecutado: lote '${res.weaned_batch_name}' (${res.calf_count} terneros)`, 'success');
    if (typeof refreshCallback === 'function') await refreshCallback();
    await loadReproductionData();
  } catch (err) {
    showToast(err.message || 'Error al ejecutar destete', 'error');
  }
}

export async function submitReclassification(e, refreshCallback) {
  if (e && typeof e.preventDefault === 'function') e.preventDefault();
  const batchId = document.getElementById('reclassBatch')?.value;
  const headsRaw = document.getElementById('reclassHeads')?.value;
  const payload = {
    target_category_id: document.getElementById('reclassTargetCategory')?.value,
    head_count: headsRaw ? parseInt(headsRaw, 10) : null,
    physiological_state: document.getElementById('reclassPhysState')?.value || 'general'
  };
  try {
    const res = await batchesApi.reclassify(batchId, payload);
    sounds.playPositiveChime();
    showToast(`Pase de categoría completado (${res.heads_reclassified} cab a ${res.target_category_name})`, 'success');
    if (typeof refreshCallback === 'function') await refreshCallback();
    await loadReproductionData();
  } catch (err) {
    showToast(err.message || 'Error en pase de categoría', 'error');
  }
}
