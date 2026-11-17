with open('static/app.js', 'r', encoding='utf-8') as f:
    code = f.read()

stack = []
for i, c in enumerate(code):
    if c in '{[(':
        stack.append((c, i))
    elif c in '}])':
        if not stack:
            print(f"Unmatched closing {c} at {i}")
            break
        top, idx = stack.pop()
        pairs = {'{': '}', '[': ']', '(': ')'}
        if pairs[top] != c:
            print(f"Mismatched {top} at {idx} and {c} at {i}")
            break
else:
    if stack:
        print(f"Unclosed open brackets: {len(stack)}, first: {stack[0]}")
    else:
        print("Perfect bracket balance!")
