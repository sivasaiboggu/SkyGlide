"""Run the same offline asset in mobile and desktop viewports."""
import os
from pathlib import Path
from urllib.parse import quote
from xml.etree import ElementTree
from playwright.sync_api import sync_playwright

asset = Path(__file__).resolve().parents[1] / 'android/src/main/assets/studio.html'
with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv('CHROME'))
    for width, command in [(360, 'flowchart Plan then Review then Ship'), (1200, 'bar chart April 16, May 22')]:
        page = browser.new_page(viewport={'width': width, 'height': 800})
        calls = []
        page.on('request', lambda r: calls.append(r.url))
        page.set_content(asset.read_text().replace('@@INPUT@@', quote(command, safe='')))
        assert page.locator('svg rect').count() == (3 if width == 360 else 2)
        assert page.evaluate("document.documentElement.scrollWidth<=innerWidth")
        with page.expect_download() as saved:
            page.click('#edit')
        xml = ElementTree.parse(saved.value.path())
        assert len(xml.findall(".//mxCell[@vertex='1']")) == page.locator('svg rect').count()
        assert len(xml.findall(".//mxCell[@edge='1']")) == (2 if width == 360 else 0)
        page.select_option('#kind', 'flow')
        page.fill('#items', 'Unsafe <img src=x>\nB & C')
        assert not page.locator('img').count()
        with page.expect_download() as saved:
            page.click('#svg')
        xml = ElementTree.parse(saved.value.path())
        assert [node.text for node in xml.findall('.//{*}text')] == ['Unsafe <img src=x>', 'B & C']
        page.fill('#items', 'One node')
        assert page.locator('#svg').is_disabled() and not page.locator('svg').count()
        assert not calls, calls
        page.close()
    browser.close()
print("PASS offline flowcharts, bar charts, editing, escaping and both exports")
