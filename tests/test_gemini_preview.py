"""No account, real media, network or desktop input."""
import base64
import io
import json
import unittest
from unittest.mock import Mock, patch
import wave

from desktop_agent import gemini_preview as g
from desktop_agent import gemini_config as c

JPEG = base64.b64encode(b"\xff\xd8test\xff\xd9").decode()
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
        for failure in [g.Failure(429, '{"error":{"message":"QuotaPerDay"}}'),
                        g.Failure(404), g.Failure(503)]:
            self.live.side_effect = failure
            self.rest.side_effect = [g.Failure(500), fixture()]
            self.assertEqual(self.ask()["model"], c.BACKUP)
        self.sleep.assert_not_called()

    def test_per_minute_bounded(self):
        self.live.side_effect = g.Failure(429, '{"error":{"details":[{"retryDelay":"7.5s"}]}}')
        with self.assertRaisesRegex(g.PreviewError, "Short-term"):
            self.ask()
        self.sleep.assert_called_once_with(7.5)
        self.assertEqual(self.live.call_count, 2)
        self.rest.assert_not_called()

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
            turn = g.Turn(request(command=command), iter([PCM]*6+["frame "+JPEG, "end"]))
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
                self.assertEqual(media[-2]["video"]["data"], JPEG)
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
