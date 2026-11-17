with open('static/app.js', 'r', encoding='utf-8') as f:
    lines = f.readlines()

for i, l in enumerate(lines, 1):
    if 'function renderAnimals()' in l:
        print(f"renderAnimals starts at line {i}")
        for j in range(i, i+150):
            if lines[j].startswith('// ==================== SELECCIÓN Y ELI'):
                print(f"renderAnimals ends around line {j}")
                break
        break
