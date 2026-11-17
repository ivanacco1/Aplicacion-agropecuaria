with open('static/app.js', 'r', encoding='utf-8') as f:
    content = f.read()

content = content.replace(".join('');\nfunction filterCalendarTasks", ".join('');\n}\n\nfunction filterCalendarTasks")
content = content.replace(".join('');\n// ==================== LIBRO SANITARIO", ".join('');\n}\n\n// ==================== LIBRO SANITARIO")
content = content.replace(".join('');\n// ==================== MODO MANGA CON", ".join('');\n}\n\n// ==================== MODO MANGA CON")
content = content.replace(".join('');\n// ==================== SELECCIÓN Y ELI", ".join('');\n}\n\n// ==================== SELECCIÓN Y ELI")

with open('static/app.js', 'w', encoding='utf-8') as f:
    f.write(content)
print("Updated joins!")
