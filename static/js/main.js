// AgroStock Ganadero - Orquestador Principal ES Module (Entry Point) & Window Bridge
import { state } from './state.js';
import { sounds, toggleMangaSound, updateSoundButtonUI } from './utils/sound.js';
import {
  escapeHtml,
  closeModal,
  openModal,
  showToast,
  withButtonLoading,
  formatNumber,
  formatCurrency,
  hapticFeedback,
  animateCountUp
} from './utils/helpers.js';
import { api } from './api.js';

import {
  loadReproductionData,
  submitBreedingSeason,
  submitPregnancyCheck,
  submitWeaning,
  submitReclassification
} from './modules/reproduction.js';

import {
  loadFieldOpsData,
  submitRainfallRecord,
  deleteRainfallRecord,
  submitInfrastructureAsset,
  changeInfrastructureStatus,
  handleGisFileUpload,
  generateDemoGisPolygons
} from './modules/fieldOps.js';

import {
  switchTab,
  getCurrentTab,
  initHashRouting,
  toggleMobileSidebar,
  closeMobileSidebar,
  openCommandPalette,
  closeCommandPalette,
  filterCommandPalette,
  renderCommandPaletteResults,
  executeCommand,
  initTheme,
  toggleTheme,
  toggleSolarMode,
  toggleFieldMode,
  initKeyboardShortcuts,
  openShortcutsModal,
  initServiceWorker,
  initOnlineListener,
  registerTabHandler
} from './modules/ui.js';

import {
  toggleRoleDropdown,
  closeRoleDropdown,
  switchActiveRole,
  updateRoleBadgeUI,
  applyRBACPermissions,
  initRBACUI
} from './modules/rbac.js';

import {
  initAuth,
  handleLoginSubmit,
  quickLogin,
  logout,
  openLoginModal,
  closeLoginModal,
  toggleLoginPasswordVisibility,
  openTeamModal,
  closeTeamModal,
  handleCreateUserSubmit,
  toggleUserStatus,
  deleteUser
} from './modules/auth.js';

import {
  loadWarehouses,
  loadSupplies,
  renderSuppliesGrid,
  openUseSupplyModal,
  setUseSupplyQty,
  confirmUseSupply,
  openAddSupplyStockModal,
  confirmAddSupplyStock,
  openSupplyMovementModal,
  submitSupplyMovement
} from './modules/supplies.js';

import {
  loadHealthEvents,
  setHealthStatusFilter,
  sortHealthTable,
  updateSortHeaderIcons,
  clearHealthFilters,
  applyHealthFilters,
  onHealthBatchSelect,
  onHealthSupplySelect,
  calculateHealthConsumption,
  submitHealthEvent,
  loadSanitarySchedule,
  setScheduleFilter,
  submitSanitaryCampaign,
  completeSanitaryCampaign,
  deleteSanitaryCampaign
} from './modules/health.js';

import {
  initMangaInputListeners,
  getSelectedQty,
  setSelectedQty,
  alterSelectedQty,
  updateMangaActionLabels,
  selectBatchForManga,
  onMangaBatchChange,
  executeMangaAction,
  openMangaDeathModal,
  confirmMangaDeath,
  openMovePaddockModal,
  onMangaCategoryFilterChange,
  updateMovePaddockPreview,
  confirmMovePaddock,
  openSaleModal,
  confirmSale,
  openCollectiveWeighModal,
  updateCollectiveWeighPreview,
  confirmCollectiveWeigh,
  openQuickWeighNumpad,
  closeQuickWeighNumpad,
  numpadPress,
  numpadBackspace,
  confirmNumpadWeigh
} from './modules/manga.js';
import {
  syncOfflineQueue,
  retryFailedMutation,
  discardFailedMutation,
  openOfflineConflictsModal,
  closeOfflineConflictsModal
} from './utils/offlineQueue.js';

import {
  loadPaddocks,
  loadCategories,
  loadBatches,
  setPaddockViewMode,
  renderPaddockCroquis,
  togglePaddockHeatmap,
  getPaddockHeatmapClass,
  handlePaddockDragStart,
  handleBatchDragStart,
  handlePaddockDragOver,
  handlePaddockDragLeave,
  handlePaddockDrop,
  openQuickPaddockTransferModal,
  onQuickTransferCategoryChange,
  onQuickTransferBatchChange,
  closeQuickTransferModal,
  confirmQuickTransfer,
  openMovePaddock,
  openMovePaddockFor,
  onMoveCategoryFilterChange,
  onMoveSourceBatchChange,
  filterBatchesTable,
  renderCalendarTasks,
  filterCalendarTasks,
  executeCalendarTask,
  openNewPaddockModal,
  submitNewPaddock,
  openNewBatchModal,
  submitNewBatch,
  openEditBatchModal,
  submitEditBatch,
  openDeleteBatchModal,
  confirmDeleteBatch,
  openManageCategoriesModal,
  submitNewCategory,
  renameCategoryItem,
  deleteCategoryItem
} from './modules/paddocks.js';

import {
  loadAnimals,
  goToAnimalPage,
  populateAnimalCategoryFilter,
  setAnimalFilterChip,
  filterAnimals,
  renderAnimals,
  setAnimalViewMode,
  sortAnimalsTable,
  toggleAnimalSelection,
  toggleSelectAllAnimals,
  updateBulkActionsBar,
  openBulkDeleteModal,
  confirmBulkDelete,
  openAnimalCard,
  updateCardReproUI,
  onCardEditReproChange,
  calcCardGestational,
  calcCardFromCalving,
  updateCardCalvingCountdown,
  setCardTargetWeight,
  updateCardSlaughterUI,
  updateCardSlaughterProjection,
  onCardSimGdpChange,
  updateCardSlaughterCountdown,
  saveCardAnimalReproStatus,
  onNewAnimalReproChange,
  calcNewAnimalGestational,
  calcNewAnimalFromCalving,
  setNewAnimalTargetWeight,
  calcNewAnimalSlaughterProjection,
  openAnimalWeighFromCard,
  openAnimalWeigh,
  onWeighInputChange,
  submitAnimalWeighing,
  submitAnimalTreatment,
  openNewAnimalModal,
  submitNewAnimal,
  renderAnimalWeightChart
} from './modules/animals.js';

import {
  loadDispatches,
  renderDispatches,
  initDispatchForm,
  onDispatchBatchChange,
  onDispatchDestTypeChange,
  updateDispatchTotalWeight,
  setDispatchAllStock,
  scrollToDispatchForm,
  submitDispatchForm,
  viewDispatchReceipt,
  toggleDispatchAnimal,
  selectCleanDispatchAnimals,
  clearDispatchAnimals
} from './modules/dispatches.js';

import {
  loadDashboardIntelligencePreview,
  loadDashboardEconomicsPreview,
  loadIntelligenceData,
  renderIntelAnimalsTable,
  filterIntelAnimals,
  loadEconomicsData,
  saveMarketPrice,
  openBatchMoveModalByName,
  submitBatchExpense,
  deleteBatchExpense,
  onShrinkageChange,
  submitSaleSettlement,
  deleteSaleSettlement,
  submitLivestockPurchase,
  deleteLivestockPurchase,
  submitFixedCost,
  deleteFixedCost
} from './modules/economics.js';

import {
  loadSummary,
  loadHistory,
  renderDashboardCharts,
  downloadExcelReport,
  downloadBackupDb,
  loadEstanciaSettings,
  applyEstanciaSettingsUI,
  openSettingsModal,
  saveEstanciaSettings,
  dismissDashboardAlert
} from './modules/reports.js';

// ==================== POBLAR SELECTORES DE FORMULARIOS ====================

export function populateFormSelects() {
  const movePaddock = document.getElementById('moveDestinationPaddock');
  if (movePaddock && state.paddocks) {
    movePaddock.innerHTML = state.paddocks.map(p => `<option value="${p.id}">${p.name} (${p.hectares} ha)</option>`).join('');
  }

  const newCat = document.getElementById('newBatchCategory');
  if (newCat && state.categories) {
    newCat.innerHTML = state.categories.map(c => `<option value="${c.id}">${c.name}</option>`).join('');
  }
  const newPad = document.getElementById('newBatchPaddock');
  if (newPad && state.paddocks) {
    newPad.innerHTML = state.paddocks.map(p => `<option value="${p.id}">${p.name}</option>`).join('');
  }

  const smSupply = document.getElementById('supplyMoveSupplySelect');
  if (smSupply && state.supplies) {
    smSupply.innerHTML = state.supplies.map(s => `<option value="${s.id}">${s.name} (${s.unit_of_measure})</option>`).join('');
  }
  const smWh = document.getElementById('supplyMoveWarehouseSelect');
  if (smWh && state.warehouses) {
    smWh.innerHTML = state.warehouses.map(w => `<option value="${w.id}">${w.name}</option>`).join('');
  }

  const hBatch = document.getElementById('healthBatchSelect');
  if (hBatch && state.batches) {
    hBatch.innerHTML = state.batches.map(b => `<option value="${b.id}" data-heads="${b.head_count}">${b.name} — ${b.category_name || 'Sin tipo'} (${b.head_count} cab en ${b.paddock_name || 'Potrero'})</option>`).join('');
    onHealthBatchSelect();
  }
  const hSupplyList = document.getElementById('healthSupplyOptions');
  if (hSupplyList && state.supplies) {
    const pharmaSupplies = state.supplies.filter(s => s.supply_type === 'medicamento' || s.supply_type === 'vacuna');
    hSupplyList.innerHTML = pharmaSupplies.map(s => `
      <option value="${s.name}">${s.withdrawal_days || 0}d carencia</option>
    `).join('');
    onHealthSupplySelect();
  }
  const hWh = document.getElementById('healthWarehouseSelect');
  if (hWh && state.warehouses) {
    hWh.innerHTML = state.warehouses.map(w => `<option value="${w.id}">${w.name}</option>`).join('');
  }
}

// ==================== RECARGA GENERAL DE DATOS ====================

export async function refreshData() {
  try {
    await Promise.all([
      loadSummary(),
      loadBatches(),
      loadPaddocks(),
      loadCategories(),
      loadWarehouses(),
      loadSupplies(),
      loadHealthEvents(),
      loadHistory(),
      loadDashboardIntelligencePreview(),
      loadDashboardEconomicsPreview()
    ]);
    populateFormSelects();
    if (window.lucide && typeof window.lucide.createIcons === 'function') {
      window.lucide.createIcons();
    }
  } catch (err) {
    console.error(err);
    showToast('Error al conectar con la base de datos', 'error');
  }
}

// ==================== REGISTRO DE HOOKS DE PESTAÑAS ====================

registerTabHandler('inteligencia', () => loadIntelligenceData());
registerTabHandler('finanzas', () => loadEconomicsData());
registerTabHandler('manga', () => {
  onMangaBatchChange();
  updateMangaActionLabels();
  updateSoundButtonUI();
});
registerTabHandler('tratamientos', () => applyHealthFilters());
registerTabHandler('plan_sanitario', () => loadSanitarySchedule());
registerTabHandler('cria', () => loadReproductionData());
registerTabHandler('caravanas', () => loadAnimals());
registerTabHandler('guias', () => {
  initDispatchForm();
  loadDispatches();
});
registerTabHandler('graficos', () => {
  if (state.summary) {
    setTimeout(() => renderDashboardCharts(state.summary), 50);
  }
});
registerTabHandler('croquis', () => {
  if (state.summary && state.summary.paddocks) {
    renderPaddockCroquis(state.summary.paddocks);
  }
  loadFieldOpsData();
});

// ==================== PATRÓN BRIDGE: EXPOSICIÓN A WINDOW ====================
// Garantiza 100% de compatibilidad con las 220+ llamadas onclick de static/index.html

Object.assign(window, {
  // Estado y utilidades
  state,
  api,
  sounds,
  escapeHtml,
  closeModal,
  openModal,
  showToast,
  withButtonLoading,
  formatNumber,
  formatCurrency,
  hapticFeedback,
  animateCountUp,
  refreshData,
  populateFormSelects,

  // Sonido
  toggleMangaSound: () => toggleMangaSound(showToast),
  updateSoundButtonUI,

  // UI, Temas, Comandos y Atajos
  switchTab,
  getCurrentTab,
  toggleMobileSidebar,
  closeMobileSidebar,
  openCommandPalette,
  closeCommandPalette,
  filterCommandPalette,
  renderCommandPaletteResults,
  executeCommand,
  initTheme,
  toggleTheme: () => toggleTheme(theme => { if (state.summary) renderDashboardCharts(state.summary); }),
  toggleSolarMode,
  toggleFieldMode,
  openShortcutsModal,

  // RBAC
  toggleRoleDropdown,
  closeRoleDropdown,
  switchActiveRole: (role) => {
    switchActiveRole(role, switchTab);
    refreshData();
  },
  applyRBACPermissions: (role) => applyRBACPermissions(role, switchTab),

  // Insumos y Bodegas
  loadWarehouses,
  loadSupplies,
  renderSuppliesGrid,
  openUseSupplyModal,
  setUseSupplyQty,
  confirmUseSupply: () => confirmUseSupply(refreshData),
  openAddSupplyStockModal,
  confirmAddSupplyStock: () => confirmAddSupplyStock(refreshData),
  openSupplyMovementModal,
  submitSupplyMovement: () => submitSupplyMovement(refreshData),

  // Sanidad y Tratamientos
  loadHealthEvents,
  setHealthStatusFilter,
  sortHealthTable,
  updateSortHeaderIcons,
  clearHealthFilters,
  applyHealthFilters,
  onHealthBatchSelect,
  onHealthSupplySelect,
  calculateHealthConsumption,
  submitHealthEvent: (e) => submitHealthEvent(e, refreshData, switchTab),
  loadSanitarySchedule,
  setScheduleFilter,
  submitSanitaryCampaign: (e) => submitSanitaryCampaign(e, refreshData),
  completeSanitaryCampaign: (id) => completeSanitaryCampaign(id, refreshData),
  deleteSanitaryCampaign: (id) => deleteSanitaryCampaign(id, refreshData),

  // Manga y Conteo
  initMangaInputListeners,
  getSelectedQty,
  setSelectedQty,
  alterSelectedQty,
  updateMangaActionLabels,
  selectBatchForManga: (batchId) => selectBatchForManga(batchId, switchTab),
  onMangaBatchChange,
  executeMangaAction: (action_type, cause) => executeMangaAction(action_type, cause, refreshData),
  openMangaDeathModal,
  confirmMangaDeath: () => confirmMangaDeath(refreshData),
  openMovePaddockModal,
  onMangaCategoryFilterChange,
  updateMovePaddockPreview,
  confirmMovePaddock: () => confirmMovePaddock(refreshData),
  openSaleModal,
  confirmSale: () => confirmSale(refreshData),

  // Potreros, Croquis y Lotes
  loadPaddocks,
  loadCategories,
  loadBatches,
  setPaddockViewMode,
  renderPaddockCroquis,
  togglePaddockHeatmap,
  getPaddockHeatmapClass,
  handlePaddockDragStart,
  handleBatchDragStart,
  handlePaddockDragOver,
  handlePaddockDragLeave,
  handlePaddockDrop,
  openQuickPaddockTransferModal,
  onQuickTransferCategoryChange,
  onQuickTransferBatchChange,
  closeQuickTransferModal,
  confirmQuickTransfer: () => confirmQuickTransfer(refreshData),
  openMovePaddock,
  openMovePaddockFor: (paddockId) => openMovePaddockFor(paddockId, switchTab),
  onMoveCategoryFilterChange,
  onMoveSourceBatchChange,
  filterBatchesTable,
  renderCalendarTasks,
  filterCalendarTasks,
  executeCalendarTask: (targetTab, targetId, category) => executeCalendarTask(targetTab, targetId, category, switchTab),
  openNewPaddockModal,
  submitNewPaddock: () => submitNewPaddock(refreshData),
  openNewBatchModal,
  submitNewBatch: () => submitNewBatch(refreshData),
  openManageCategoriesModal,
  submitNewCategory: () => submitNewCategory(populateFormSelects),
  renameCategoryItem: (id, name) => renameCategoryItem(id, name, populateFormSelects),
  deleteCategoryItem: (id) => deleteCategoryItem(id, populateFormSelects),
  openEditBatchModal,
  submitEditBatch: () => submitEditBatch(refreshData),
  openDeleteBatchModal,
  confirmDeleteBatch: () => confirmDeleteBatch(refreshData),

  // Cría, Reproducción, Destete y Pase de Categoría
  loadReproductionData,
  submitBreedingSeason: (e) => submitBreedingSeason(e, refreshData),
  submitPregnancyCheck: (e) => submitPregnancyCheck(e, refreshData),
  submitWeaning: (e) => submitWeaning(e, refreshData),
  submitReclassification: (e) => submitReclassification(e, refreshData),

  // Pluviometría, Infraestructura y Mapa GIS
  loadFieldOpsData,
  submitRainfallRecord: (e) => submitRainfallRecord(e, refreshData),
  deleteRainfallRecord,
  submitInfrastructureAsset,
  changeInfrastructureStatus,
  handleGisFileUpload: (e) => handleGisFileUpload(e, refreshData),
  generateDemoGisPolygons: () => generateDemoGisPolygons(refreshData),

  // Caravanas, Trazabilidad, Gestación y Faena
  loadAnimals,
  goToAnimalPage,
  populateAnimalCategoryFilter,
  setAnimalFilterChip,
  filterAnimals,
  renderAnimals,
  setAnimalViewMode,
  sortAnimalsTable,
  toggleAnimalSelection,
  toggleSelectAllAnimals,
  updateBulkActionsBar,
  openBulkDeleteModal,
  confirmBulkDelete: () => confirmBulkDelete(refreshData),
  openAnimalCard,
  updateCardReproUI,
  onCardEditReproChange,
  calcCardGestational,
  calcCardFromCalving,
  updateCardCalvingCountdown,
  setCardTargetWeight,
  updateCardSlaughterUI,
  updateCardSlaughterProjection,
  onCardSimGdpChange,
  updateCardSlaughterCountdown,
  saveCardAnimalReproStatus,
  onNewAnimalReproChange,
  calcNewAnimalGestational,
  calcNewAnimalFromCalving,
  setNewAnimalTargetWeight,
  calcNewAnimalSlaughterProjection,
  openAnimalWeighFromCard,
  openAnimalWeigh,
  onWeighInputChange,
  submitAnimalWeighing: () => submitAnimalWeighing(refreshData),
  submitAnimalTreatment,
  openNewAnimalModal,
  submitNewAnimal,
  renderAnimalWeightChart,

  // Guías y Remitos
  loadDispatches,
  renderDispatches,
  initDispatchForm,
  onDispatchBatchChange,
  onDispatchDestTypeChange,
  updateDispatchTotalWeight,
  setDispatchAllStock,
  scrollToDispatchForm,
  submitDispatchForm: () => submitDispatchForm(refreshData),
  viewDispatchReceipt,
  toggleDispatchAnimal,
  selectCleanDispatchAnimals,
  clearDispatchAnimals,

  // Inteligencia y Economía
  loadDashboardIntelligencePreview,
  loadDashboardEconomicsPreview,
  loadIntelligenceData,
  renderIntelAnimalsTable,
  filterIntelAnimals,
  loadEconomicsData,
  saveMarketPrice,
  openBatchMoveModalByName,
  submitBatchExpense,
  deleteBatchExpense,
  onShrinkageChange,
  submitSaleSettlement,
  deleteSaleSettlement,
  submitLivestockPurchase,
  deleteLivestockPurchase,
  submitFixedCost,
  deleteFixedCost,

  // Pesadas Colectivas, Numpad Manga y Cola Offline
  openCollectiveWeighModal,
  updateCollectiveWeighPreview,
  confirmCollectiveWeigh: () => confirmCollectiveWeigh(refreshData),
  openQuickWeighNumpad,
  closeQuickWeighNumpad,
  numpadPress,
  numpadBackspace,
  confirmNumpadWeigh: () => confirmNumpadWeigh(refreshData),
  syncOfflineQueue: () => syncOfflineQueue(refreshData),
  retryFailedMutation: (id) => retryFailedMutation(id, refreshData),
  discardFailedMutation,
  openOfflineConflictsModal,
  closeOfflineConflictsModal,

  // Reportes y Ajustes
  loadSummary,
  loadHistory,
  renderDashboardCharts,
  downloadExcelReport,
  downloadBackupDb,
  loadEstanciaSettings,
  applyEstanciaSettingsUI,
  openSettingsModal,
  saveEstanciaSettings,
  dismissDashboardAlert,

  // Autenticación Real y Gestión de Usuarios
  handleLoginSubmit: (e) => handleLoginSubmit(e, refreshData),
  quickLogin: (role) => quickLogin(role, refreshData),
  logout,
  openLoginModal,
  closeLoginModal,
  toggleLoginPasswordVisibility,
  openTeamModal,
  closeTeamModal,
  handleCreateUserSubmit,
  toggleUserStatus,
  deleteUser
});

// ==================== INICIALIZACIÓN DE LA APLICACIÓN ====================

document.addEventListener('DOMContentLoaded', () => {
  initServiceWorker(refreshData);
  initOnlineListener(refreshData);
  initTheme();
  initKeyboardShortcuts();
  loadEstanciaSettings();
  initMangaInputListeners();
  initRBACUI(switchTab);
  initHashRouting();
  initAuth(refreshData);
  updateSoundButtonUI();
  refreshData();

  if (window.lucide && typeof window.lucide.createIcons === 'function') {
    window.lucide.createIcons();
  }
});
