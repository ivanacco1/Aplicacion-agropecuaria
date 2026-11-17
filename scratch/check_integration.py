with open('static/index.html', encoding='utf-8') as f:
    html = f.read()

with open('static/app.js', encoding='utf-8') as f:
    js = f.read()

# Check for presence of key elements
elements = [
    'dashboardCategoryChart',
    'dashboardStockingChart',
    'cardAnimalWeightChart',
    'themeToggleBtn',
    'btnAnimalViewCards',
    'btnAnimalViewTable',
    'animalsTableView',
    'animalsTableBody',
    'editBatchModal',
    'deleteBatchModal',
    'shortcutsModal',
    'settingsModal'
]

for el in elements:
    in_html = el in html
    in_js = el in js
    print(f"Element '{el}': in_html={in_html}, in_js={in_js}")
