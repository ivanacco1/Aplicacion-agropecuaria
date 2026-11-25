// AgroStock Ganadero - Estado Centralizado de la Aplicación

export const state = {
  // Datos principales sincronizados con la API
  summary: null,
  batches: [],
  paddocks: [],
  categories: [],
  warehouses: [],
  supplies: [],
  healthEvents: [],
  animals: [],
  dispatches: [],
  visibleAnimals: [],

  // Preferencias de usuario y entorno
  theme: localStorage.getItem('agrostock_theme') || 'light',
  soundEnabled: localStorage.getItem('agrostock_sound') !== 'false', // Por defecto activado
  toastTimeout: null,
  showHeatmap: false,
  paddockViewMode: 'cards',

  // Filtros y ordenamiento en Libro Sanitario
  healthFilterText: '',
  healthFilterStatus: 'all', // 'all', 'active', 'ready'
  healthSortColumn: null, // 'vacuna', 'lote', 'cantidad', 'aplicado', 'apto_faena', 'cantidad_consumida'
  healthSortDirection: 'asc', // 'asc' o 'desc'

  // Filtros, vistas y ordenamiento en Módulo Animales
  animalFilterChip: 'todos',
  animalViewMode: 'cards', // 'cards' o 'table'
  animalSortColumn: null, // 'tag', 'name', 'weight', 'gdp'
  animalSortDirection: 'asc',
  animalPage: 0,
  animalPageSize: 24,
  animalTotal: 0,
  animalTotalPages: 1,
  selectedAnimalIds: new Set(),

  // Operaciones de Manga, Pesaje y Ficha
  selectedMangaBatchId: null,
  activeSupplyForUse: null,
  activeSupplyForAdd: null,
  activeAnimalIdForWeigh: null,
  currentWeighPrevWeight: 0,
  currentCardAnimalId: null,
  currentCardAnimalData: null,

  // Calendario y tareas
  calendarFilter: 'all',
  calendarTasks: [],

  // Referencias a instancias de Chart.js
  dashboardCategoryChart: null,
  dashboardStockingChart: null,
  animalWeightChart: null,

  // Ajustes de estancia (KPIs personalizados, objetivos de peso, etc.)
  estanciaSettings: null
};

export default state;
