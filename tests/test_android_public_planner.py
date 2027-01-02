import base64
import io
import json
import socket
import struct
import unittest
from unittest.mock import Mock, patch

from PIL import Image
import android_public_planner as bridge


class AndroidTransport(unittest.TestCase):
    def test_no_truncated_data_or_incomplete_frame(self):
        a,b=socket.socketpair()
        with a,b:
            a.sendall(struct.pack(">I",2027)+b"ab")
            a.shutdown(socket.SHUT_WR)
            self.assertEqual(bridge.number(b),2027)
            with self.assertRaises(EOFError):
                bridge.exact(b,3)

    @patch.object(bridge.http.client,"HTTPSConnection")
    def test_only_fixture_image_and_schema_go_to_fixed_endpoint(self,https):
        image=io.BytesIO()
        Image.new("RGB",(40,40)).save(image,"JPEG")
        payload=dict(policy="fixture",schema={"type":"object"},goal="Section example",jpeg=base64.b64encode(image.getvalue()).decode())
        key="TESTONLY"*5
        meter=Mock()
        with self.assertRaises(AssertionError):
            bridge.plan(dict(payload,extra="unexpected"),key,meter)
        https.assert_not_called()
        http=https.return_value
        response=http.getresponse.return_value
        response.status=200
        response.read.return_value=json.dumps({"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"{}"}]}}]}).encode()
        self.assertEqual(bridge.plan(payload,key,meter),b"{}")
        self.assertEqual(https.call_args.args[0],bridge.cfg.HOST)
        method,path,body,headers=http.request.call_args.args
        self.assertEqual(method,"POST")
        self.assertEqual(path,"/v1beta/models/"+bridge.cfg.FLASH+":generateContent")
        self.assertNotIn(key,path+body)
        self.assertEqual(headers["x-goog-api-key"],key)
        self.assertEqual(json.loads(body)["generationConfig"]["responseJsonSchema"],payload["schema"])
        meter.completed.assert_called_once_with(bridge.cfg.FLASH)
        response.read.return_value=response.read.return_value.replace(b"{}",key.encode())
        with self.assertRaises(AssertionError):
            bridge.plan(payload,key,meter)
        self.assertEqual(http.close.call_count,2)
