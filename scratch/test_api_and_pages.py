import urllib.request
import json

def test_backend():
    print("Testing /api/summary...")
    req = urllib.request.urlopen("http://localhost:8000/api/summary")
    assert req.status == 200
    summary = json.loads(req.read().decode())
    print("✓ Summary OK:", f"{summary['total_heads']} cabezas, {summary['total_paddocks']} potreros")
    print("✓ Herd GDP:", summary.get('herd_gdp_text'), f"({summary.get('herd_avg_gdp')})")
    print("✓ Calendar tasks:", len(summary.get('calendar_tasks', [])))
    for task in summary.get('calendar_tasks', [])[:3]:
        print(f"   [{task['urgency']}] {task['category']}: {task['title']} ({task['subtitle'][:60]}...)")

    print("\nTesting /api/animals...")
    req_animals = urllib.request.urlopen("http://localhost:8000/api/animals")
    assert req_animals.status == 200
    animals = json.loads(req_animals.read().decode())
    print(f"✓ Animals OK: {len(animals)} animals loaded")
    for a in animals[:3]:
        print(f"   Caravana: {a['tag_number']} | Peso: {a['weight_kg']} kg | GDP: {a.get('gdp_text')} ({a.get('gdp_level')}) | Repro: {a.get('reproductive_status')}")

    print("\nTesting /api/animals/{id} detail...")
    first_id = animals[0]['id']
    req_detail = urllib.request.urlopen(f"http://localhost:8000/api/animals/{first_id}")
    assert req_detail.status == 200
    detail = json.loads(req_detail.read().decode())
    print(f"✓ Detail OK for {detail['tag_number']}: {len(detail.get('events', []))} events, GDP: {detail.get('gdp_text')}")
    weigh_events = [e for e in detail.get('events', []) if e['event_type'] == 'pesaje']
    print(f"   Pesajes count: {len(weigh_events)}")
    for we in weigh_events:
        print(f"   - {we['event_date']}: {we['weight_kg']} kg, diff: {we.get('interval_gain_kg')} kg, GDP: {we.get('interval_gdp_text')}")

    print("\nTesting index.html serving...")
    req_index = urllib.request.urlopen("http://localhost:8000/static/index.html")
    assert req_index.status == 200
    html = req_index.read().decode('utf-8')
    assert "paddocksCroquisView" in html
    assert "calendarTasksSection" in html
    assert "kpiHerdGdp" in html
    print("✓ index.html has paddocksCroquisView, calendarTasksSection, and kpiHerdGdp!")

    print("\nTesting app.js serving...")
    req_js = urllib.request.urlopen("http://localhost:8000/static/app.js")
    assert req_js.status == 200
    js = req_js.read().decode('utf-8')
    assert "renderPaddockCroquis" in js
    assert "renderCalendarTasks" in js
    assert "setPaddockViewMode" in js
    assert "onWeighInputChange" in js
    print("✓ app.js has all required methods!")

    print("\nALL VERIFICATIONS PASSED SUCCESSFULLY!")

if __name__ == "__main__":
    test_backend()
