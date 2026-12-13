import argparse
import json
import secrets
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse


parser = argparse.ArgumentParser(description="Учебный API Master Flow, без сторонних библиотек")
parser.add_argument("--host", default="127.0.0.1")
parser.add_argument("--port", type=int, default=8080)
parser.add_argument("--delay", type=float, default=0.5, help="Задержка ответа в секундах")
parser.add_argument("--scenario", default="ok",
                    choices=["ok", "empty", "401", "404", "409", "429", "500", "timeout", "invalid-json"],
                    help="Ошибка один раз, затем обычные ответы; empty оставляет список пустым")
parser.add_argument("--fail-page", type=int, default=1, help="На какой странице показать ошибку")
args = parser.parse_args()
data = json.loads(Path(__file__).with_name("data.json").read_text(encoding="utf-8"))
sessions = set()
lock = threading.Lock()
failure_sent = False


class Handler(BaseHTTPRequestHandler):
    def log_message(self, format, *values):
        pass  # Заголовки, токены и ответы не записываются в логи.

    def send_json(self, status, value, headers=None):
        self.send_bytes(status, json.dumps(value, ensure_ascii=False).encode("utf-8"), headers)

    def send_bytes(self, status, body, headers=None):
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Connection", "close")
        self.close_connection = True
        for key, value in (headers or {}).items():
            self.send_header(key, value)
        self.end_headers()
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
            pass

    def do_POST(self):
        if self.path != "/api/session":
            return self.send_json(404, {"code": "not_found"})
        token = secrets.token_urlsafe(32)
        with lock:
            sessions.add(token)
        self.send_json(200, {"token": token})

    def do_GET(self):
        global failure_sent
        authorization = self.headers.get("Authorization", "")
        with lock:
            authorized = authorization.startswith("Bearer ") and authorization[7:] in sessions
        if not authorized:
            return self.send_json(401, {"code": "session_expired"})
        url = urlparse(self.path)
        time.sleep(max(0, args.delay))
        records = sorted(data["appointments"], key=lambda item: (item["startTime"], item["id"]))
        if args.scenario == "empty":
            records = []
        if url.path == "/api/services":
            return self.send_json(200, data["services"])
        if url.path == "/api/clients":
            return self.send_json(200, data["clients"])
        if url.path.startswith("/api/appointments/"):
            try:
                record_id = int(url.path.rsplit("/", 1)[1])
            except ValueError:
                return self.send_json(400, {"code": "invalid_id"})
            record = next((item for item in records if item["id"] == record_id), None)
            return self.send_json(200, record) if record else self.send_json(404, {"code": "not_found"})
        if url.path != "/api/appointments":
            return self.send_json(404, {"code": "not_found"})
        query = parse_qs(url.query)
        try:
            offset = int(query.get("cursor", ["0"])[0])
            limit = int(query.get("limit", ["3"])[0])
            service_id = int(query.get("serviceId", ["0"])[0])
            if offset < 0 or not 1 <= limit <= 100:
                raise ValueError()
        except ValueError:
            return self.send_json(400, {"code": "invalid_query"})
        with lock:
            fail = (not failure_sent and args.scenario not in ("ok", "empty")
                    and offset // limit + 1 == args.fail_page)
            if fail:
                failure_sent = True
        if fail:
            if args.scenario == "invalid-json":
                return self.send_bytes(200, b'{"items":')
            if args.scenario == "timeout":
                time.sleep(12)
            else:
                return self.send_json(int(args.scenario), {"code": "schedule_changed"},
                                      {"Retry-After": "3"} if args.scenario == "429" else None)
        name = query.get("q", [""])[0].strip().casefold()
        service = next((item["name"] for item in data["services"] if item["id"] == service_id), None)
        matching = [item for item in records if name in item["clientName"].casefold()
                    and (service_id == 0 or item["serviceName"] == service)]
        end = offset + limit
        self.send_json(200, {
            "items": matching[offset:end],
            "nextCursor": str(end) if end < len(matching) else None,
            "dayCount": len(records),
            "dayRevenue": sum(item["price"] for item in records),
            "nextAppointment": records[0] if records else None,
            "dayPreview": records[:3],
        })


if __name__ == "__main__":
    server = ThreadingHTTPServer((args.host, args.port), Handler)
    print(f"Master Flow API: http://{args.host}:{args.port}/api/", flush=True)
    print("Остановка: Ctrl+C", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
