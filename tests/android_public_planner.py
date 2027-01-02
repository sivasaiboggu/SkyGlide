"""Live Android test transport. Only receives the instrumentation test layout."""
import base64
import http.client
import io
import json
import os
import re
import secrets
import socket
import struct
import subprocess
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from desktop_agent import gemini_config as cfg
from desktop_agent.gemini_preview import decode_json, Meter
from PIL import Image


def exact(channel, count):
    buf = bytearray()
    while len(buf) < count:
        part = channel.recv(count - len(buf))
        if not part:
            raise EOFError
        buf.extend(part)
    return bytes(buf)


def number(channel):
    return struct.unpack(">I",exact(channel,4))[0]


def plan(packet, key, meter):
    assert set(packet) == {"policy","goal","schema","jpeg"}
    assert len(packet["goal"]) < 300 and "Section " in packet["goal"]
    with Image.open(io.BytesIO(base64.b64decode(packet["jpeg"],validate=True)),formats=["JPEG"]) as img:
        assert max(img.size)<=1000
        img.verify()
    body = {"systemInstruction":{"parts":[{"text":packet["policy"]}]},
            "contents":[{"role":"user","parts":[
                {"inlineData":{"mimeType":"image/jpeg","data":packet["jpeg"]}},
                {"text":packet["goal"]}]}],
            "generationConfig":{"responseMimeType":"application/json",
                "thinkingConfig":{"thinkingLevel":cfg.THINKING},"responseJsonSchema":packet["schema"]}}
    meter.reserve(cfg.FLASH)
    client = http.client.HTTPSConnection(cfg.HOST,timeout=18)
    try:
        client.request("POST","/v1beta/models/"+cfg.FLASH+":generateContent",json.dumps(body),
                       {"Content-Type":"application/json","x-goog-api-key":key})
        response=client.getresponse()
        if response.status!=200:
            print("Provider status",response.status,flush=True)
            raise RuntimeError
        raw=response.read(cfg.MAX_RESPONSE+1)
        assert len(raw)<=cfg.MAX_RESPONSE
        item,=decode_json(raw)["candidates"]
        assert item["finishReason"]=="STOP"
        part,=[p for p in item["content"]["parts"] if not p.get("thought")]
        result=part["text"]
        assert key not in result and len(result.encode())<=32768
        return result.encode()
    finally:
        client.close()
        meter.completed(cfg.FLASH)


def main():
    key=os.environ.pop("GEMINI_API_KEY","")
    if not key:
        sys.exit("No repository secret")
    name="sg"+secrets.token_hex(12)
    meter=Meter(":memory:")
    port=int(subprocess.check_output(["adb","forward","tcp:0","localabstract:"+name]))
    # Neither adb nor the app inherits the credential.
    command=["adb","shell","am","instrument","-w","-e","sgPractice",name,
             "-e","class","dev.glidecue.LivePlannerTest",
             "dev.glidecue.test/androidx.test.runner.AndroidJUnitRunner"]
    result=subprocess.Popen(command,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    try:
        deadline=time.monotonic()+60
        while time.monotonic()<deadline and result.poll() is None:
            channel=socket.create_connection(("127.0.0.1",port),timeout=4)
            try:
                if number(channel)==2027:
                    break
            except (EOFError,OSError):
                pass
            channel.close()
            time.sleep(.5)
        else:
            sys.exit("Practice app did not open")
        with channel:
            channel.settimeout(50)
            for trial in range(1,4):
                for turn in (1,2):
                    print("Android emulator live trial",trial,"turn",turn,flush=True)
                    count=number(channel)
                    assert 1<=count<=2_000_000
                    reply=plan(decode_json(exact(channel,count)),key,meter)
                    channel.sendall(struct.pack(">I",len(reply))+reply)
                assert number(channel)==0
                print("PASS live Android emulator tap, readback, neighbor unchanged",trial,flush=True)
        log=result.communicate(timeout=25)[0]
        assert result.returncode==0 and b"OK (1 test)" in log
    except (Exception,SystemExit):
        try:
            # Return source line numbers only. Instrumentation output can
            # contain model text and should never enter the job log.
            output=result.communicate(timeout=5)[0]
            lines=re.findall(rb'LivePlannerTest\.kt:(\d+)',output)
            if lines:
                print("Device check failed at test lines", [int(n) for n in lines[:4]], flush=True)
        except subprocess.TimeoutExpired:
            pass
        raise
    finally:
        if result.poll() is None:
            result.terminate()
        subprocess.run(["adb","forward","--remove","tcp:"+str(port)],check=False)


if __name__=="__main__":
    try:
        main()
    except Exception as exc:
        sys.exit("Android live check failed at "+type(exc).__name__)
