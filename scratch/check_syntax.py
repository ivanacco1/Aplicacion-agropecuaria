with open('static/app.js', 'r', encoding='utf-8') as f:
    text = f.read()

stack = []
pairs = {')': '(', '}': '{', ']': '['}
line = 1
col = 0
in_str = False
str_char = ''
in_line_comment = False
in_block_comment = False

i = 0
n = len(text)
errors = []
while i < n:
    c = text[i]
    if c == '\n':
        line += 1
        col = 0
        in_line_comment = False
        i += 1
        continue
    col += 1
    if in_line_comment:
        i += 1
        continue
    if in_block_comment:
        if c == '*' and i + 1 < n and text[i+1] == '/':
            in_block_comment = False
            i += 2
            col += 1
            continue
        i += 1
        continue
    if in_str:
        if c == '\\':
            i += 2
            col += 1
            continue
        if c == str_char:
            in_str = False
        i += 1
        continue
    if c == '/' and i + 1 < n and text[i+1] == '/':
        in_line_comment = True
        i += 2
        continue
    if c == '/' and i + 1 < n and text[i+1] == '*':
        in_block_comment = True
        i += 2
        continue
    if c in ('"', "'", '`'):
        in_str = True
        str_char = c
        i += 1
        continue
    if c in ('(', '{', '['):
        stack.append((c, line, col))
    elif c in (')', '}', ']'):
        if not stack:
            errors.append(f'Unmatched closing {c} at {line}:{col}')
        else:
            top, tl, tc = stack.pop()
            if top != pairs[c]:
                errors.append(f'Mismatched {c} at {line}:{col}, expected matching for {top} from {tl}:{tc}')
    i += 1

print('Remaining unclosed count:', len(stack))
if errors:
    print('Errors:', errors[:5])
else:
    print('Bracket verification PASSED cleanly!')
