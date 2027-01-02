"""Synthetic media and loopback fixtures only. No provider or desktop input."""
import base64
import io
import json
import unittest
from unittest.mock import Mock, patch
import wave

from desktop_agent import gemini_preview as g
from desktop_agent import gemini_config as c

def image(color="white",width=12):
    from PIL import Image
    buf = io.BytesIO()
    Image.new("RGB", (width, 8),color).save(buf,"JPEG")
    return base64.b64encode(buf.getvalue()).decode()


JPEG = image()
PCM = base64.b64encode(b"\x02\x03"*640).decode()


def request(**changes):
    return {"mode": "live", "approved18": True, "key": "X"*32, "image": JPEG,
            "command": "Find Save", **changes}


def fixture():
    return g.run({"mode": "demo"}, None, iter(()))["proposal"]


class Socket:
    def __init__(self, *messages):
        self.sent = []
        self.replies = iter([{"setupComplete": {}}, *messages])

    def send(self, value):
        self.sent.append(json.loads(value))

    def recv(self, timeout):
        return json.dumps(next(self.replies))


class PreviewTests(unittest.TestCase):
    def setUp(self):
        self.meter = Mock()
        self.live = self.enterContext(patch.object(g, "live", return_value=fixture()))
        self.rest = self.enterContext(patch.object(g, "rest", return_value=fixture()))
        self.sleep = self.enterContext(patch.object(g.time, "sleep"))

    def ask(self, **changes):
        return g.run(request(**changes), self.meter, iter(()))

    @patch.object(g.http.client, "HTTPSConnection")
    def test_one_session_speech_grant(self, http):
        args = dict(mode="speechToken", approved18=True, billingOff=True, key="X"*32)
        for change in [dict(approved18=False), dict(billingOff=1), dict(image=JPEG), dict(command="Go"), dict(language="unsafe")]:
            with self.assertRaises(g.PreviewError):
                g.run({**args, **change}, self.meter, iter(()))
        http.assert_not_called()
        self.meter.reserve.assert_not_called()
        connection = http.return_value
        response = connection.getresponse.return_value
        response.status = 200
        response.read.return_value = b'{"name":"auth_tokens/mocksession","ignored":"private"}'
        self.assertEqual(g.run(args, self.meter, iter(())), {"token":"auth_tokens/mocksession"})
        self.meter.reserve.assert_called_once_with(c.TRANSCRIBE)
        self.meter.completed.assert_called_once_with(c.TRANSCRIBE)
        method, url, body, headers = connection.request.call_args.args
        self.assertEqual((method, url), ("POST","/v1beta/auth_tokens"))
        self.assertEqual(headers["x-goog-api-key"],args["key"])
        self.assertNotIn(args["key"],body)
        self.assertEqual(json.loads(body), {"uses":1, "bidiGenerateContentSetup":{
            "model":"models/gemini-transcribe-live-1",
            "generationConfig":{"responseModalities":["TEXT"]},
            "inputAudioTranscription":{"languageCodes":[], "mode":"VERBATIM",
                "customVocabulary":["SkyGlide","Gemini","Notepad","Chrome","Microsoft Edge","Calculator","File Explorer","Paint","Firefox","browser","tab","tabs","scroll","zoom","window","desktop","folder","bookmark","address bar","search box","नोटपैड","क्रोम","टैब","स्क्रॉल","నోట్‌ప్యాడ్","క్రోమ్","ట్యాబ్","స్క్రోల్"]}}})
        self.live.assert_not_called()
        self.rest.assert_not_called()
        connection.close.assert_called_once()
        for language in ("hi-IN","te-IN","en-IN","en-US"):
            g.run({**args,"language":language},self.meter,iter(()))
            data=json.loads(connection.request.call_args.args[2])
            self.assertEqual(data["bidiGenerateContentSetup"]["inputAudioTranscription"]["languageCodes"],[language])
            self.assertTrue(data["bidiGenerateContentSetup"]["realtimeInputConfig"]["automaticActivityDetection"]["disabled"])

    @patch.object(g.http.client, "HTTPSConnection")
    def test_speech_rejects_quota_redirects_and_untrusted_output(self, http):
        args = dict(mode="speechToken", approved18=True, billingOff=True, key="X"*32)
        response = http.return_value.getresponse.return_value
        for status, data in [(401,b"private"),(403,b"private"),(429,b"private"),(302,b"private"),
            (200,b"x"*8193),(200,b'{"name":"auth_tokens/invalid?more"}'),
            (200,json.dumps({"name":"auth_tokens/"+args["key"]}).encode())]:
            response.status = status
            response.read.return_value = data
            with self.assertRaises(g.PreviewError) as err:
                g.run(args, self.meter, iter(()))
            self.assertNotIn(args["key"],str(err.exception))
            self.assertNotIn("private",str(err.exception))
        self.assertEqual(http.return_value.request.call_count, 7)
        self.assertEqual(self.meter.completed.call_count, 7)

    def test_consent_before_network(self):
        for arg in (False, "yes", 1, None):
            with self.assertRaises(g.PreviewError):
                self.ask(approved18=arg)
        self.assertEqual(self.ask(mode="demo", key="")["model"], "Offline")
        self.assertEqual(self.ask(mode="usage", key=""), {})
        self.meter.reserve.assert_not_called()
        self.live.assert_not_called()
        self.rest.assert_not_called()

    def test_standard_and_manual_routes(self):
        self.assertEqual(self.ask()["model"], c.LIVE)
        self.rest.assert_not_called()
        self.assertEqual(self.ask(mode="helium")["model"], c.MANUAL)
        self.assertEqual(self.ask(mode="flash")["model"], c.FLASH)

    def test_daily_and_unavailable(self):
        for failure in [g.Failure(404), g.Failure(503)]:
            self.live.side_effect = failure
            self.rest.side_effect = [g.Failure(500), fixture()]
            self.assertEqual(self.ask()["model"], c.BACKUP)
        self.sleep.assert_not_called()

    def test_no_upload_after_quota(self):
        for body in ('{"error":{"message":"QuotaPerDay"}}', '{"error":{"details":[{"retryDelay":"7.5s"}]}}'):
            self.live.side_effect = g.Failure(429, body)
            with self.assertRaisesRegex(g.PreviewError, "Usage limit"):
                self.ask()
        self.sleep.assert_not_called()
        self.assertEqual(self.live.call_count, 2)
        self.rest.assert_not_called()

    def test_pause_only_for_short_quota_on_existing_tasks(self):
        history = [["zoom_in", "zoom in", 12, "sent"]]
        self.live.side_effect = g.Failure(429, '{"error":{"details":[{"retryDelay":"7.5s"}]}}')
        with self.assertRaises(g.PauseForQuota) as pause:
            self.ask(history=history)
        self.assertEqual(pause.exception.seconds, 8)
        for reason in ['{"error":{"message":"QuotaPerDay"}}', '{"error":{"details":[{"retryDelay":"20s"}]}}']:
            self.live.side_effect = g.Failure(429, reason)
            with self.assertRaises(g.PreviewError) as result:
                self.ask(history=history)
            self.assertNotIsInstance(result.exception, g.PauseForQuota)
        self.rest.assert_not_called()
        self.assertEqual(self.live.call_count, 3)

    def test_initial_typed_task_throttle_keeps_the_goal_without_retry(self):
        self.live.side_effect = g.Failure(429, '{"error":{"details":[{"retryDelay":"5s"}]}}')
        with self.assertRaises(g.PauseForQuota) as pause:
            self.ask(history=[])
        self.assertEqual(pause.exception.seconds, 5)
        self.assertEqual(self.live.call_count, 1)
        self.rest.assert_not_called()
        self.sleep.assert_not_called()

    def test_device_cap(self):
        meter = g.Meter(":memory:")
        meter.db.execute("INSERT INTO usage VALUES(?,?,?,?)", (c.FLASH, meter.day(),100,0))
        meter.db.commit()
        with self.assertRaisesRegex(g.PreviewError, "Daily usage"):
            meter.reserve(c.LIVE)
        self.assertEqual(sum(meter.counts().values()),100)
        meter.db.close()

    def test_fail_closed(self):
        for code in (400, 401, 403, 302):
            self.live.side_effect = g.Failure(code)
            with self.assertRaises(g.PreviewError):
                self.ask()
        self.rest.assert_not_called()
        self.live.side_effect = g.Failure(500)
        self.rest.side_effect = g.Failure(503)
        with self.assertRaisesRegex(g.PreviewError, "No selected"):
            self.ask()
        self.assertEqual(self.rest.call_count, 2)

    def test_model_is_not_a_credential(self):
        with self.assertRaisesRegex(g.PreviewError, "API key"):
            g.run(request(key=c.FLASH), Mock(),iter(()))
        self.live.assert_not_called()
        self.rest.assert_not_called()

    def test_invalid_results(self):
        for change in [{"x": True}, {"x": -1}, {"y": 1001}, {"end_x": 1.5}, {"type": "shell"},
                       {"keys": ["Alt"]}, {"text": "\x00"}, {"new": 42}]:
            p = fixture()
            p["action"].update(change)
            with self.assertRaises(g.PreviewError):
                g.validate(p)
        for change in [{"status": "done"}, {"speak_text": ""}, {"needs_confirmation": 0}]:
            with self.assertRaises(g.PreviewError):
                g.validate({**fixture(), **change})

    def test_live_voice_and_typed(self):
        for command in ["", "find Save"]:
            client = Socket({"toolCall": {"functionCalls": [{"name": g.TOOL, "args": fixture()}]}})
            turn = g.Turn(request(command=command), iter([PCM]*6+["frame "+image("blue"), "end"]))
            self.assertEqual(g.live_turn(client, turn), fixture())
            setup = client.sent[0]["setup"]
            self.assertEqual(setup["tools"][0]["functionDeclarations"][0]["behavior"], "BLOCKING")
            media = [x["realtimeInput"] for x in client.sent[1:]]
            if command:
                self.assertEqual(media[-1], {"text": command})
                self.assertEqual(len(media), 2)
            else:
                self.assertEqual(media[0], {"activityStart": {}})
                self.assertEqual(media[2]["audio"]["mimeType"], "audio/pcm;rate=16000")
                self.assertEqual(media[-2]["video"]["data"], image("blue"))
                self.assertEqual(media[-1], {"activityEnd": {}})

    def test_interruption_and_tool_rejection(self):
        call = {"name": g.TOOL, "args": fixture()}
        for msg in [{"serverContent": {"interrupted": True}}, {"toolCallCancellation": {}},
                    {"toolCall": {"functionCalls": [call, call]}},
                    {"toolCall": {"functionCalls": [dict(call, name="run")]}}]:
            with self.assertRaises(g.PreviewError):
                g.live_turn(Socket(msg), g.Turn(request(), iter(())))

    def test_fallback_wav_in_same_request(self):
        def drop(key, turn):
            def emit(data):
                if len(turn.pcm) == 3*1280:
                    raise g.Failure(503)
            turn.stream(emit)
        self.live.side_effect = drop
        parts = []
        self.rest.side_effect = lambda model, key, turn: parts.extend(turn.parts()) or fixture()
        g.run(request(command=""), self.meter, iter([PCM]*9+["end"]))
        self.assertEqual(len(parts), 2)
        self.assertEqual(parts[0]["inlineData"]["data"], JPEG)
        wav = base64.b64decode(parts[1]["inlineData"]["data"])
        with wave.open(io.BytesIO(wav), "rb") as f:
            self.assertEqual(f.getparams()[:4], (1, 2, 16000, 9*640))
            self.assertEqual(f.readframes(9*640), base64.b64decode(PCM)*9)

    def test_cancelled_input_never_falls_through(self):
        with self.assertRaises(g.PreviewError):
            g.run(request(command="", mode="flash"), self.meter, iter([PCM]*6))
        self.rest.assert_not_called()

    def test_response_cooldown_spans_fallback_and_next_session(self):
        import tempfile
        from pathlib import Path

        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "counts.db"
            first = g.Meter(path)
            other = g.Meter(path)
            try:
                self.live.side_effect = g.Failure(503)
                # Slow connection before the error, then a fast REST reply.
                with patch.object(g.time, "time", side_effect=[100, 103, 103, 107, 108, 110, 112]):
                    self.assertEqual(g.run(request(), first, iter(()))["model"], c.FLASH)
                    other.reserve(c.BACKUP)
                self.assertEqual([call.args for call in self.sleep.call_args_list], [(4,), (2,)])
                self.assertEqual(other.counts()[c.FLASH], 1)
            finally:
                first.db.close()
                other.db.close()

    def test_meter_spacing_and_rollover(self):
        meter = g.Meter(":memory:")
        self.addCleanup(meter.db.close)
        with patch.object(g.time, "time", side_effect=[100, 102, 104]):
            meter.reserve(c.LIVE)
            meter.reserve(c.FLASH)
        self.sleep.assert_called_once_with(2)
        self.assertEqual(meter.counts()[c.LIVE], 1)
        with patch.object(meter, "day", return_value="next"):
            self.assertFalse(any(meter.counts().values()))


class WireTests(unittest.TestCase):
    @patch.object(g.http.client, "HTTPSConnection")
    def test_rest_wire_and_early_finish(self, http):
        conn = http.return_value
        response = conn.getresponse.return_value
        response.status = 200
        turn = g.Turn(request(), iter(()))
        key = request()["key"]
        candidate = {"finishReason": "STOP", "content": {"parts": [{"text": json.dumps(fixture())}]}}
        response.read.return_value = json.dumps({"candidates": [candidate]}).encode()
        self.assertEqual(g.rest(c.FLASH, key, turn), fixture())
        method, url, body, headers = conn.request.call_args.args
        self.assertEqual(headers["x-goog-api-key"], key)
        self.assertNotIn(key, url+body)
        self.assertEqual(json.loads(body)["generationConfig"]["responseJsonSchema"], g.SCHEMA)
        candidate["finishReason"] = "MAX_TOKENS"
        response.read.return_value = json.dumps({"candidates": [candidate]}).encode()
        with self.assertRaises(g.PreviewError):
            g.rest(c.FLASH, key, turn)

    @patch("websockets.sync.client.connect")
    def test_live_key_in_header(self, connect):
        connect.return_value.__enter__.return_value = Socket({"toolCall": {
            "functionCalls": [{"name": g.TOOL, "args": fixture()}]}})
        key = request()["key"]
        g.live(key, g.Turn(request(), iter(())))
        self.assertNotIn(key, connect.call_args.args[0])
        self.assertEqual(connect.call_args.kwargs["additional_headers"]["x-goog-api-key"], key)
        self.assertIsNone(connect.call_args.kwargs["proxy"])


class BoundaryTests(unittest.TestCase):
    def test_loopback_live_protocol(self):
        # Exercise the actual pinned transport and ordering without a Google account.
        from threading import Thread
        from websockets.sync.server import serve

        received = []
        key = request()["key"]

        def handle(ws):
            received.append((ws.request.path, ws.request.headers["x-goog-api-key"]))
            received.append(json.loads(ws.recv(timeout=3))["setup"])
            ws.send('{"setupComplete":{}}')
            while True:
                packet = json.loads(ws.recv(timeout=3))["realtimeInput"]
                received.append(next(iter(packet)))
                if "activityEnd" in packet:
                    break
            ws.send(json.dumps({"toolCall": {"functionCalls": [
                {"name": g.TOOL, "args": fixture()}]}}))

        with serve(handle, "127.0.0.1", 0) as server:
            endpoint = f"ws://127.0.0.1:{server.socket.getsockname()[1]}/preview"
            thread = Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                with patch.object(c, "LIVE_URL", endpoint):
                    turn = g.Turn(request(command=""), iter([PCM]*6+["end"]))
                    self.assertEqual(g.live(key, turn), fixture())
            finally:
                server.shutdown()
                thread.join(3)
        self.assertEqual(received[0], ("/preview", key))
        self.assertEqual(received[1]["model"], "models/"+c.LIVE)
        self.assertEqual(received[2:], ["activityStart", "video"]+["audio"]*6+["activityEnd"])


    def test_images_verified_before_reserving(self):
        for invalid in ("bad", base64.b64encode(b"\xff\xd8bad\xff\xd9").decode(), image(width=1281)):
            meter = Mock()
            with self.assertRaises(g.PreviewError):
                g.run(request(image=invalid),meter,iter(()))
            meter.reserve.assert_not_called()

    def test_identical_frames_skipped_and_session_bounded(self):
        turn = g.Turn(request(command=""), iter([PCM]*6+["frame "+JPEG]*10+["end"]))
        events=[]
        turn.stream(events.append)
        self.assertEqual(sum("video" in e for e in events),1)
        with self.assertRaises(g.PreviewError):
            g.Turn(request(command=""),iter(["frame "+JPEG]*c.MAX_FRAMES)).stream(lambda x: None)

    def test_long_request_preserves_full_audio_until_silence(self):
        turn = g.Turn(request(command=""),iter([PCM]*600+["end"]))
        turn.stream(lambda x: None)
        self.assertEqual(len(turn.pcm),600*1280)
        with self.assertRaises(g.PreviewError):
            g.Turn(request(command=""),iter([PCM]*(c.MAX_PACKETS+1)+["end"])).stream(lambda x: None)

    def test_pending_draft_is_limited_to_user_literals(self):
        req=request(command="open Issues then fill the Topic field with Moon",
                    history=[["click","",1,"sent"]],pendingDraft=["Topic","Moon"])
        self.assertIn('["Topic", "Moon"]',g.Turn(req,iter(())).prompt)
        for draft in (["Topic","screen text"],["","Moon"],"Topic",["Topic","Moon",1]):
            with self.assertRaises(g.PreviewError):
                g.Turn({**req,"pendingDraft":draft},iter(()))

    def test_review_can_only_increase(self):
        p = fixture()
        p["action"].update(text="Send")
        self.assertTrue(g.validate(p)["needs_confirmation"])
        for keys in (["ctrl","alt","del"],["shell"],["enter","tab"]):
            p = fixture()
            p["action"].update(type="hotkey", keys=keys)
            with self.assertRaises(g.PreviewError):
                g.validate(p)
        for zoom in ("zoom_in","zoom_out"):
            p = fixture()
            p["action"].update(type=zoom)
            self.assertEqual(g.validate(p),p)

    def test_single_action_policy_never_imports_clipboard_contents(self):
        for keys, review in [(["ctrl","f"],False),(["ctrl","w"],True),(["enter"],True)]:
            item=fixture()
            item["action"].update(type="hotkey", keys=keys)
            self.assertEqual(g.validate(item)["needs_confirmation"], review)
        item=fixture()
        item["action"].update(type="hotkey",keys=["ctrl","v"])
        with self.assertRaises(g.PreviewError):
            g.validate(item)
        item=fixture()
        item["action"].update(type="type",text="Hyderabad")
        self.assertFalse(g.validate(item)["needs_confirmation"])
        item["needs_confirmation"]=True
        self.assertTrue(g.validate(item)["needs_confirmation"])

    def test_duplicate_or_sensitive_fields(self):
        with self.assertRaises(g.PreviewError):
            g.decode_json('{"action":{}, "action":null}')
        p = fixture()
        p["speak_text"] = "API key: confidential"
        with self.assertRaises(g.PreviewError):
            g.validate(p)
        p["speak_text"] = request()["key"]
        with patch.object(g,"live",return_value=p),self.assertRaises(g.PreviewError):
            g.run(request(),Mock(),iter(()))

    def test_key_and_quota_errors_do_not_leak_or_spend(self):
        error = g.Failure(400,json.dumps({"error":{"details":[{"reason":"API_KEY_INVALID"}]}}))
        self.assertEqual(error.code,401)
        with patch.object(g,"live",side_effect=error),patch.object(g,"rest") as rest:
            with self.assertRaises(g.PreviewError) as ex:
                g.run(request(),Mock(),iter(()))
            self.assertIn("Replace it",str(ex.exception))
            self.assertNotIn(request()["key"],str(ex.exception))
            rest.assert_not_called()

class TaskContext(unittest.TestCase):
    @patch.object(g.http.client, "HTTPSConnection")
    def test_spoken_task_goal_survives_live_fallback(self, http):
        turn = g.Turn(request(history=[], command=""), iter([PCM]*6+["end"]))
        client = Socket({"serverContent": {"turnComplete": True}})
        with self.assertRaises(g.Failure):
            g.live_turn(client, turn)
        setup = client.sent[0]["setup"]["systemInstruction"]["parts"][0]["text"]
        self.assertIn("entire spoken request", setup)
        self.assertEqual(g.Turn(request(command=""), iter(())).instruction, g.INSTRUCTION)
        response = http.return_value.getresponse.return_value
        response.status = 200
        candidate = {"finishReason": "STOP", "content": {"parts": [{"text": json.dumps(fixture())}]}}
        response.read.return_value = json.dumps({"candidates": [candidate]}).encode()
        g.rest(c.FLASH, request()["key"], turn)
        body = json.loads(http.return_value.request.call_args.args[2])
        self.assertTrue(setup.startswith(body["systemInstruction"]["parts"][0]["text"]))
        self.assertIn("entire spoken request", body["systemInstruction"]["parts"][0]["text"])
        self.assertEqual(body["contents"][0]["parts"][-1]["inlineData"]["mimeType"], "audio/wav")


    def test_missing_control_replan_is_not_a_dispatch(self):
        args = request(history=[["click","",1,"missing"]])
        self.assertIn("No click was sent",g.Turn(args,iter(())).prompt)
        for action in [["type","",1,"missing"],["click","arbitrary",1,"missing"]]:
            with self.assertRaises(g.PreviewError):
                g.Turn(request(history=[action]),iter(()))

    def test_long_tasks_and_recovery(self):
        history = [["scroll", "down", i, "sent"] for i in range(40,45)]
        turn = g.Turn(request(history=history, stalled=2), iter(()))
        self.assertIn("another visible route", turn.prompt)
        self.assertIn("Find Save", turn.prompt)
        for bad in (-1, True, 3, "1"):
            with self.assertRaises(g.PreviewError):
                g.Turn(request(history=history, stalled=bad), iter(()))

    def test_goal_and_five_recent_results(self):
        rows = [["scroll", "down", i, "sent"] for i in range(5,10)]
        turn = g.Turn(request(history=rows), iter(()))
        self.assertTrue(turn.parts()[-1]["text"].endswith("Find Save"))
        self.assertIn(json.dumps(rows), turn.prompt)
        for history in [rows+rows, rows[::-1], [["type", "x", 10, "verified"]],
                        [["password", "", 1, "sent"]], [["wait", "", 1, "approve"]]]:
            with self.assertRaises(g.PreviewError):
                g.Turn(request(history=history), iter(()))
