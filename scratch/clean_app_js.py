with open('static/app.js', 'r', encoding='utf-8') as f:
    content = f.read()

# Let's inspect the block to replace
snippet_start = "\n\n  // Renderizar Vista Tabla Compacta (Opción 6)"
snippet_end = "  renderAnimals();\n}\n"

# Remove the 4 duplicate occurrences
while snippet_start in content:
    idx1 = content.find(snippet_start)
    idx2 = content.find(snippet_end, idx1) + len(snippet_end)
    content = content[:idx1] + content[idx2:]

with open('static/app.js', 'w', encoding='utf-8') as f:
    f.write(content)

print("Remaining occurrences of setAnimalViewMode:", content.count("function setAnimalViewMode"))
