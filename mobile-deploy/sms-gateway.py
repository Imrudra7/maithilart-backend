#!/usr/bin/env python3
"""
Lightweight Termux Android SIM SMS Gateway for MaithilArt notification-service.
Receives POST {"to": "+91...", "message": "..."} and sends via termux-sms-send.
Usage:
  SMS_GATEWAY_TOKEN=mysecret python3 mobile-deploy/sms-gateway.py
"""
import json
import os
import subprocess
from http.server import BaseHTTPRequestHandler, HTTPServer

PORT = int(os.environ.get("SMS_GATEWAY_PORT", "8099"))
TOKEN = os.environ.get("SMS_GATEWAY_TOKEN", "")


class SmsHandler(BaseHTTPRequestHandler):
    def do_POST(self):
        if TOKEN:
            auth = self.headers.get("Authorization", "")
            if auth != f"Bearer {TOKEN}":
                self.send_response(401)
                self.end_headers()
                self.wfile.write(b'{"error":"unauthorized"}')
                return

        length = int(self.headers.get("Content-Length", "0"))
        body = self.rfile.read(length)
        try:
            data = json.loads(body.decode("utf-8"))
            to = str(data.get("to", "")).strip()
            msg = str(data.get("message", "")).strip()
            if not to or not msg:
                self.send_response(400)
                self.end_headers()
                self.wfile.write(b'{"error":"missing to or message"}')
                return

            subprocess.run(["termux-sms-send", "-n", to, msg], check=True)
            self.send_response(200)
            self.end_headers()
            self.wfile.write(b'{"status":"sent"}')
        except Exception as e:
            self.send_response(500)
            self.end_headers()
            self.wfile.write(json.dumps({"error": str(e)}).encode("utf-8"))


if __name__ == "__main__":
    print(f"[sms-gateway] Listening on 0.0.0.0:{PORT}")
    HTTPServer(("0.0.0.0", PORT), SmsHandler).serve_forever()
