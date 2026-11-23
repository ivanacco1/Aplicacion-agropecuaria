import re
import json
import sys
from playwright.sync_api import sync_playwright

def get_js(filename):
    with open(filename, 'r', encoding='utf-8') as f:
        content = f.read()
    match = re.search(r'````js\s*\n(.*?)\n````', content, re.DOTALL) or re.search(r'```js\s*\n(.*?)\n```', content, re.DOTALL)
    if not match:
        raise ValueError(f"No js block in {filename}")
    return match.group(1).strip()

slop_js = get_js(r'.agents\skills\unshite\slop-probe.md')
qa_js = get_js(r'.agents\skills\unshite\qa-probe.md')

url = "http://127.0.0.1:8000"

def login_and_prepare(page):
    page.goto(url, wait_until='networkidle')
    page.wait_for_timeout(1000)
    page.evaluate("""() => {
        if (typeof window.quickLogin === 'function') {
            window.quickLogin('OWNER');
        } else {
            const btn = document.querySelector('button[onclick*="OWNER"]');
            if (btn) btn.click();
        }
        const modal = document.getElementById('authLoginModal');
        if (modal) {
            modal.classList.add('hidden');
            modal.style.display = 'none';
        }
    }""")
    page.wait_for_timeout(2000)

print(f"Launching Chrome to audit {url} (with authenticated session)...")
with sync_playwright() as p:
    browser = p.chromium.launch(executable_path=r'C:\Program Files\Google\Chrome\Application\chrome.exe', headless=True)
    
    # 1. Desktop Slop Probe at 1440x900
    print("\n--- Running AI Slop Probe at 1440x900 ---")
    page_desktop = browser.new_page(viewport={'width': 1440, 'height': 900})
    login_and_prepare(page_desktop)
    slop_result = page_desktop.evaluate(slop_js)
    
    # 2. Desktop QA Probe at 1440x900
    print("--- Running QA Probe at 1440x900 ---")
    qa_desktop_result = page_desktop.evaluate(qa_js)
    
    # 3. Mobile QA Probe at 390x844
    print("--- Running QA Probe at 390x844 (Mobile) ---")
    page_mobile = browser.new_page(viewport={'width': 390, 'height': 844})
    login_and_prepare(page_mobile)
    qa_mobile_result = page_mobile.evaluate(qa_js)
    
    browser.close()

results = {
    "slop": slop_result,
    "qa_desktop": qa_desktop_result,
    "qa_mobile": qa_mobile_result
}

with open("scratch/unshite_results.json", "w", encoding="utf-8") as f:
    json.dump(results, f, indent=2, ensure_ascii=False)

print("\n=== AUDIT COMPLETE ===")
print(f"AI Slop Score: {slop_result.get('score')} / 100 ({slop_result.get('grade')})")
print(f"Findings ({len(slop_result.get('findings', []))}):")
for f in slop_result.get('findings', []):
    print(f"  - [{f.get('type')}] {f.get('title')}: {f.get('points')} pts penalty")
    for ex in f.get('examples', [])[:3]:
        print(f"      * {ex}")

qa_d_issues = qa_desktop_result.get('issues', [])
print(f"\nQA Desktop Broken Details: {len(qa_d_issues)}")
for f in qa_d_issues[:10]:
    print(f"  - [{f.get('type')}] {f.get('where')}: {f.get('detail')}")

qa_m_issues = qa_mobile_result.get('issues', [])
print(f"\nQA Mobile Broken Details: {len(qa_m_issues)}")
for f in qa_m_issues[:10]:
    print(f"  - [{f.get('type')}] {f.get('where')}: {f.get('detail')}")
