"""Time events in packaged panels against identical, in-process host responses."""
import math, os, statistics, sys
from pathlib import Path
from playwright.sync_api import sync_playwright

HOST = """
window.calls=[];
window.hostBridge=async raw=>{
 const [,op,arg,kind,value]=raw.split('|').map(decodeURIComponent);
 if(op==='personal')return JSON.stringify({glide:{ready:true,localMode:true}});
 if(op==='onboarding')return false;
 if(op==='look')return {windowId:'5',pid:7,id:12,title:'Editor',labels:[]};
 if(op==='act')calls.push([performance.now(),kind,value]);
 return true;
}
"""
RUN = """async mode=>{
 const input=document.getElementById('command');
 const q='scroll down';
 calls.length=0;
 const t=performance.now();
 if(mode==='partial'){
   signal('partial',q);
   if(document.getElementById('heard').textContent!==q||calls.length)throw Error('partial');
   return performance.now()-t;
 }
 if(mode==='voice')await signal('heard',q);
 else {input.value=q;input.form.requestSubmit()}
 for(let i=0;i<100&&!calls.length;i++)await Promise.resolve();
 if(calls.length!==1||calls[0][1]!=='scroll'||calls[0][2]!=='down')throw Error(JSON.stringify(calls));
 return calls[0][0]-t;
}"""

def measure(files):
    with sync_playwright() as pw:
        browser=pw.chromium.launch(executable_path=os.getenv('CHROME'))
        print('Chromium',browser.version,'· ms · simulated bridge · 51 samples after 5 warmups')
        for mode in ('typed','partial','voice'):
            pages=[]
            for path in files:
                page=browser.new_page()
                page.add_init_script(HOST)
                page.goto(Path(path).resolve().as_uri())
                page.wait_for_selector('#mic',timeout=4000)
                if mode!='typed':
                    page.click('#mic')
                    page.evaluate("signal('micReady','')")
                pages.append((path,page,[]))
            for i in range(56):
                for path,page,samples in (pages if i%2 else reversed(pages)):
                    value=page.evaluate(RUN,mode)
                    if i>=5:
                        samples.append(value)
            for path,page,samples in pages:
                print(mode,Path(path).name,'median %.2f p95 %.2f'%(
                    statistics.median(samples), sorted(samples)[math.ceil(.95*len(samples))-1]))
                page.close()
        browser.close()

if __name__=='__main__':
    measure(sys.argv[1:] or ['dist/Windows/panel.html'])
