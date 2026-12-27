"""Verify the local timing fixture without opening a real microphone."""
import os
from pathlib import Path

from playwright.sync_api import sync_playwright

page_path = Path(__file__).resolve().parents[1]/"tools"/"voice-scroll.html"
with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv("CHROME"))
    page = browser.new_page()
    errors = []
    page.on("pageerror", lambda error: errors.append(str(error)))
    # Provide an oscillator through the browser's real Web Audio analyser.
    page.add_init_script("""Object.defineProperty(navigator.mediaDevices, "getUserMedia", {
      value:async()=>{
        window.gen=new AudioContext()
        window.output=gen.createMediaStreamDestination()
        window.sound=gen.createOscillator()
        sound.connect(output)
        return output.stream
      }})""")
    page.goto(page_path.as_uri())
    assert page.evaluate("""()=>{
        function replay(at,y,voice){
          const t=new Trial(0,400)
          for(let i=0;i<1000;i+=16)t.step(i,.002,400)
          if(voice)for(let i=1100;i<=1600;i+=20)t.step(i,.07,400)
          return t.step(at,0,y)
        }
        return [replay(2210,415,true),replay(1670,450,true),replay(1750,360,true),
                replay(12100,400,true),replay(12100,400,false)]
    }""") == [dict(onset=1110,end=610),dict(error="Early scroll or noise"),
              dict(error="Wrong direction"),dict(error="No scroll"),dict(error="No speech detected")]
    page.click("#start")
    page.locator("#state").filter(has_text="Say").wait_for(state="visible")
    page.evaluate("sound.start()")
    page.wait_for_timeout(550)
    page.evaluate("sound.stop()")
    page.wait_for_timeout(510)
    page.mouse.wheel(0, 220)
    page.locator("#results").filter(has_text="1 of 1 timed").wait_for(state="visible",timeout=4000)
    assert page.evaluate("output.stream.getTracks().every(t=>t.readyState==='ended')")
    page.click("#start")
    page.locator("#state").filter(has_text="Stay").wait_for(state="visible")
    page.click("#stop")
    assert page.evaluate("output.stream.getTracks().every(t=>t.readyState==='ended') && samples.length===1")
    assert not errors, errors
    print('PASS timing fixture, synthetic signal, wheel, misses and capture cleanup')
    browser.close()
