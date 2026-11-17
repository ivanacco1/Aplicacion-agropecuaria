with open('static/app.js', 'r', encoding='utf-8') as f:
    content = f.read()

# Let's count occurrences
print("Count of setAnimalViewMode:", content.count("function setAnimalViewMode"))
