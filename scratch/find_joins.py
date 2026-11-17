with open('static/app.js', 'r', encoding='utf-8') as f:
    content = f.read()

# Let's search for ").join('');" without a closing bracket
import re
matches = [m.start() for m in re.finditer(r"\.join\(''\);", content)]
for m in matches:
    print(repr(content[m:m+50]))
    print("---")
